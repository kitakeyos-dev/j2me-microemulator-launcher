package me.kitakeyos.j2me.domain.injection.service;

import me.kitakeyos.j2me.domain.emulator.model.EmulatorInstance;
import me.kitakeyos.j2me.domain.injection.model.ExecutionHandle;
import me.kitakeyos.j2me.domain.injection.model.InjectionLogger;

/**
 * Compiles a Java snippet and runs it inside an instance.
 */
public interface ScriptConsole {

    /** False when the launcher runs on a JRE (no compiler): the console is hidden then. */
    boolean isAvailable();

    /**
     * Compile and start {@code source}.
     *
     * @param onDone called once it finishes, fails or is stopped (on the script's thread)
     * @throws Exception with the compiler's messages when it does not compile
     */
    ExecutionHandle start(EmulatorInstance instance, String source, InjectionLogger log, Runnable onDone)
            throws Exception;
}
