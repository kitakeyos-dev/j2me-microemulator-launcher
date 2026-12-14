/**
 * MicroEmulator
 * Copyright (C) 2006-2007 Bartek Teodorczyk <barteo@barteo.net>
 * Copyright (C) 2006-2007 Vlad Skarzhevskyy
 * <p>
 * It is licensed under the following two licenses as alternatives:
 * 1. GNU Lesser General Public License (the "LGPL") version 2.1 or any newer version
 * 2. Apache License (the "AL") Version 2.0
 * <p>
 * You may not use this file except in compliance with at least one of
 * the above two licenses.
 * <p>
 * You may obtain a copy of the LGPL at
 * http://www.gnu.org/licenses/old-licenses/lgpl-2.1.txt
 * <p>
 * You may obtain a copy of the AL at
 * http://www.apache.org/licenses/LICENSE-2.0
 * <p>
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the LGPL or the AL for the specific language governing permissions and
 * limitations.
 *
 * @version $Id: Injected.java 1605 2008-02-25 21:07:14Z barteo $
 */
package me.kitakeyos.j2me.infrastructure.bytecode;

import me.kitakeyos.j2me.application.config.ApplicationConfig;
import me.kitakeyos.j2me.domain.emulator.model.EmulatorInstance;
import me.kitakeyos.j2me.domain.emulator.service.EmulatorRuntime;
import me.kitakeyos.j2me.domain.network.service.NetworkService;
import me.kitakeyos.j2me.infrastructure.network.MonitoredSocket;

import java.io.File;
import java.io.IOException;
import java.io.Serializable;
import java.net.Socket;
import java.net.URL;
import java.net.URLConnection;
import java.nio.file.Paths;

/**
 * @author vlads
 *
 *         This code is added to MIDlet application to solve problems with
 *         security policy while running in Applet and Webstart.
 *         Also solves resource loading paterns commonly used in MIDlet and not
 *         aceptable in Java SE application
 *         The calls to this code is injected by ClassLoader or "Save for
 *         Web...".
 *         <p>
 *         This class is used instead injected one when application is running
 *         in Applet with MicroEmulator.
 *
 *         Serializable is just internal flag to verify tha proper class is
 *         loaded by application.
 */
@SuppressWarnings("unused")
public final class SystemCallHandler implements Serializable {

    private static final long serialVersionUID = -1L;

    /**
     * We don't need to instantiate the class, all access is static
     */
    private SystemCallHandler() {

    }

    public static void exit(int instanceId, int status) {
        EmulatorInstance emulatorInstance = EmulatorRuntime.lookup().findInstance(instanceId);
        if (emulatorInstance != null) {
            // Stops it off this game thread and takes it off screen
            EmulatorRuntime.tabs().removeInstanceTab(emulatorInstance);
        }
    }

    /**
     * MicroEmulator's home (RMS record stores live here). Each profile has its
     * own folder, so a profile keeps its save data whatever instance number it runs as.
     */
    public static File initMEHomePath(int instanceId) {
        EmulatorInstance instance = EmulatorRuntime.lookup().findInstance(instanceId);
        if (instance != null && instance.getDataDirectory() != null) {
            return instance.getDataDirectory();
        }
        return Paths.get(ApplicationConfig.DATA_DIR, ApplicationConfig.RMS_DIR, "instance-" + instanceId).toFile();
    }

    public static URLConnection openUrlConnection(URL url, int instanceId) throws IOException {
        return NetworkService.getInstance().openUrlConnection(instanceId, url);
    }

    public static Socket createSocket(int instanceId, String host, int port) throws IOException {
        // Delegate to NetworkService for redirection, proxy, and logging
        Socket realSocket = NetworkService.getInstance()
                .createSocket(instanceId, host, port);

        // Wrap with MonitoredSocket for packet capture
        Socket socket = new MonitoredSocket(
                realSocket, instanceId, host, port);

        // Track socket in emulator instance for cleanup
        EmulatorInstance emulatorInstance = EmulatorRuntime.lookup().findInstance(instanceId);
        if (emulatorInstance != null) {
            emulatorInstance.addSocket(socket);
        }
        return socket;
    }

}
