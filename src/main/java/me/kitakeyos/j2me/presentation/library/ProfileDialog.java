package me.kitakeyos.j2me.presentation.library;

import me.kitakeyos.j2me.domain.emulator.model.EmulatorConfig;
import me.kitakeyos.j2me.domain.network.model.ProxySettings;
import me.kitakeyos.j2me.domain.profile.model.Profile;
import me.kitakeyos.j2me.presentation.common.dialog.MessageDialog;
import me.kitakeyos.j2me.presentation.common.format.Speeds;
import me.kitakeyos.j2me.presentation.common.i18n.Messages;

import javax.swing.*;
import java.awt.*;
import java.util.List;

/**
 * Edits a profile in place. Changes apply the next time it starts, except the
 * proxy, which applies to its next connection.
 */
final class ProfileDialog {

    private ProfileDialog() {
    }

    /** @return true when the user pressed OK and the profile was changed */
    static boolean edit(Component parent, Profile profile, List<EmulatorConfig> emulators) {
        JTextField name = new JTextField(profile.getName(), 20);
        JComboBox<EmulatorConfig> emulator = new JComboBox<>(emulators.toArray(new EmulatorConfig[0]));
        for (EmulatorConfig e : emulators) {
            if (e.getId().equals(profile.getEmulatorId())) {
                emulator.setSelectedItem(e);
            }
        }
        JSpinner width = new JSpinner(new SpinnerNumberModel(profile.getDisplayWidth(), 128, 800, 1));
        JSpinner height = new JSpinner(new SpinnerNumberModel(profile.getDisplayHeight(), 128, 1000, 1));
        JButton emulatorSize = new JButton(Messages.get("profile.useEmulatorSize"));
        emulatorSize.addActionListener(e -> {
            EmulatorConfig selected = (EmulatorConfig) emulator.getSelectedItem();
            if (selected != null) {
                width.setValue(selected.getDefaultDisplayWidth());
                height.setValue(selected.getDefaultDisplayHeight());
            }
        });
        JComboBox<Double> speed = Speeds.combo(profile.getSpeed());
        JCheckBox fullDisplay = new JCheckBox(Messages.get("profile.fullDisplay"), profile.isFullDisplay());
        fullDisplay.setToolTipText(Messages.get("profile.fullDisplay.tooltip"));
        ProxyEditor proxy = new ProxyEditor(profile.getProxy());

        JPanel size = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        size.add(width);
        size.add(new JLabel("×"));
        size.add(height);
        size.add(emulatorSize);

        JPanel form = new JPanel(new GridBagLayout());
        GridBagConstraints c = new GridBagConstraints();
        c.insets = new Insets(4, 4, 4, 4);
        c.anchor = GridBagConstraints.WEST;
        c.fill = GridBagConstraints.HORIZONTAL;
        row(form, c, Messages.get("profile.name"), name);
        row(form, c, Messages.get("profile.emulator"), emulator);
        row(form, c, Messages.get("profile.size"), size);
        row(form, c, Messages.get("profile.speed"), speed);
        row(form, c, "", fullDisplay);
        row(form, c, Messages.get("profile.proxy"), proxy);

        while (true) {
            int result = JOptionPane.showConfirmDialog(parent, form, Messages.get("profile.edit.title"),
                    JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
            if (result != JOptionPane.OK_OPTION) {
                return false;
            }
            String newName = name.getText().trim();
            ProxySettings newProxy;
            try {
                if (newName.isEmpty()) {
                    throw new IllegalArgumentException(Messages.get("profile.error.name"));
                }
                newProxy = proxy.getProxy();
            } catch (IllegalArgumentException e) {
                MessageDialog.showError(parent, Messages.get("common.error"), e.getMessage());
                continue;
            }
            profile.setName(newName);
            profile.setProxy(newProxy);
            EmulatorConfig selected = (EmulatorConfig) emulator.getSelectedItem();
            if (selected != null) {
                profile.setEmulatorId(selected.getId());
            }
            profile.setDisplayWidth((Integer) width.getValue());
            profile.setDisplayHeight((Integer) height.getValue());
            profile.setSpeed((Double) speed.getSelectedItem());
            profile.setFullDisplay(fullDisplay.isSelected());
            return true;
        }
    }

    static void row(JPanel form, GridBagConstraints c, String label, JComponent field) {
        c.gridy++;
        c.gridx = 0;
        c.weightx = 0;
        form.add(new JLabel(label), c);
        c.gridx = 1;
        c.weightx = 1;
        form.add(field, c);
    }
}
