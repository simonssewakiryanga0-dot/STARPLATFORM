package com.starplatform.desktop;

/**
 * Non-Application entry point used by jpackage and native Windows .exe launchers
 * so JavaFX initializes cleanly from the packaged classpath.
 */
public final class StarDesktopLauncher {

    private StarDesktopLauncher() {}

    public static void main(String[] args) {
        StarDesktopApp.main(args);
    }
}
