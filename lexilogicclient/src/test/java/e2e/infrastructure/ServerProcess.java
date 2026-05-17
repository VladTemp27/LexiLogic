package e2e.infrastructure;

import org.amalgam.lexilogicserver.HeadlessServerMain;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

public class ServerProcess {

    private static final int PORT = 2018;
    private static final String HOST = "localhost";

    private final CountDownLatch readyLatch = new CountDownLatch(1);

    public void start() {
        HeadlessServerMain.runHeadless(readyLatch, PORT, HOST);
    }

    public void awaitReady(int timeoutSeconds) throws InterruptedException {
        if (!readyLatch.await(timeoutSeconds, TimeUnit.SECONDS)) {
            throw new IllegalStateException(
                "Server did not bind servants within " + timeoutSeconds + "s");
        }
    }

    public void stop() {
        // Server runs as a daemon thread; it exits automatically with the JVM.
    }
}
