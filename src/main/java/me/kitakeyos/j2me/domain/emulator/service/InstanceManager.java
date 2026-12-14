package me.kitakeyos.j2me.domain.emulator.service;

import me.kitakeyos.j2me.domain.emulator.input.InputSynchronizer;
import me.kitakeyos.j2me.domain.emulator.model.EmulatorInstance;
import me.kitakeyos.j2me.domain.emulator.model.EmulatorInstance.InstanceState;
import me.kitakeyos.j2me.domain.emulator.repository.InstanceRegistry;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * The live instances, with an ID pool so IDs are reused.
 */
public class InstanceManager implements InstanceRegistry {

    // COW: instances start and stop on worker threads while the UI reads the list
    private final List<EmulatorInstance> instances = new CopyOnWriteArrayList<>();
    private final InstanceIdPool idPool = new InstanceIdPool();
    private final List<Runnable> instanceChangeListeners = new CopyOnWriteArrayList<>();
    private InputSynchronizer inputSynchronizer;

    public void setInputSynchronizer(InputSynchronizer inputSynchronizer) {
        this.inputSynchronizer = inputSynchronizer;
    }

    @Override
    public void addInstance(EmulatorInstance instance) {
        instances.add(instance);
        fireInstanceChanged();
    }

    @Override
    public void removeInstance(EmulatorInstance instance) {
        if (instances.remove(instance)) {
            idPool.releaseId(instance.getInstanceId());
            fireInstanceChanged();
        }
    }

    /** Listeners run on the thread that changed the list. */
    public void addInstanceChangeListener(Runnable listener) {
        instanceChangeListeners.add(listener);
    }

    private void fireInstanceChanged() {
        for (Runnable listener : instanceChangeListeners) {
            listener.run();
        }
    }

    public List<EmulatorInstance> getInstances() {
        return new ArrayList<>(instances);
    }

    @Override
    public List<EmulatorInstance> getRunningInstances() {
        List<EmulatorInstance> running = new ArrayList<>();
        for (EmulatorInstance instance : instances) {
            if (instance.getState() == InstanceState.RUNNING) {
                running.add(instance);
            }
        }
        return running;
    }

    @Override
    public EmulatorInstance findInstance(int instanceId) {
        for (EmulatorInstance instance : instances) {
            if (instance.getInstanceId() == instanceId) {
                return instance;
            }
        }
        return null;
    }

    /** The instance (starting or running) of a profile, or null. */
    public EmulatorInstance findByProfile(String profileId) {
        for (EmulatorInstance instance : instances) {
            if (profileId.equals(instance.getProfileId())) {
                return instance;
            }
        }
        return null;
    }

    public int getNextInstanceId() {
        return idPool.acquireId();
    }

    // ===== Input sync =====

    public void setInputSynchronizationEnabled(boolean enabled) {
        if (inputSynchronizer != null) {
            inputSynchronizer.setEnabled(enabled);
        }
    }

    public void setInputScaleBySize(boolean scaleBySize) {
        if (inputSynchronizer != null) {
            inputSynchronizer.setScaleBySize(scaleBySize);
        }
    }

    public boolean isInputScaleBySize() {
        return inputSynchronizer != null && inputSynchronizer.isScaleBySize();
    }

    public void setSyncedInstanceIds(Set<Integer> instanceIds) {
        if (inputSynchronizer != null) {
            inputSynchronizer.setSyncedInstanceIds(instanceIds);
        }
    }

    public Set<Integer> getSyncedInstanceIds() {
        return inputSynchronizer != null ? inputSynchronizer.getSyncedInstanceIds() : Collections.<Integer>emptySet();
    }

    public void notifyInstanceStarted(EmulatorInstance instance) {
        if (inputSynchronizer != null && inputSynchronizer.isEnabled()) {
            inputSynchronizer.attachListenersToInstance(instance);
        }
        fireInstanceChanged();
    }

    public void notifyInstanceStopping(EmulatorInstance instance) {
        if (inputSynchronizer != null && inputSynchronizer.isEnabled()) {
            inputSynchronizer.detachListenersFromInstance(instance);
        }
    }
}
