package org.amalgam.lexilogicserver;

import org.amalgam.lexilogicserver.model.microservices.serverHandler.ORBServer;
import org.amalgam.lexilogicserver.model.microservices.serverHandler.ORBServerCallback;

import java.util.concurrent.CountDownLatch;

public class HeadlessServerMain implements ORBServerCallback {

    private final CountDownLatch readyLatch;

    public HeadlessServerMain(CountDownLatch readyLatch) {
        this.readyLatch = readyLatch;
    }

    @Override
    public void notifyServantsBinded() {
        readyLatch.countDown();
    }

    @Override
    public void notifyServerShutdown() {
        // no-op for headless test infrastructure
    }

    public static void runHeadless(CountDownLatch readyLatch, int port, String host) {
        HeadlessServerMain callback = new HeadlessServerMain(readyLatch);
        ORBServer server = new ORBServer(callback, port, host);
        Thread thread = new Thread(server, "headless-orb-server");
        thread.setDaemon(true);
        thread.start();
    }
}
