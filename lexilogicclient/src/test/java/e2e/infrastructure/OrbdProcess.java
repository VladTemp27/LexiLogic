package e2e.infrastructure;

import java.io.IOException;

public class OrbdProcess {

    private static final int PORT = 2018;
    private Process process;

    public void start() throws IOException, InterruptedException {
        ProcessBuilder pb = new ProcessBuilder("orbd", "-ORBInitialPort", String.valueOf(PORT));
        pb.redirectErrorStream(true);
        pb.redirectOutput(ProcessBuilder.Redirect.DISCARD);
        process = pb.start();

        long deadline = System.currentTimeMillis() + 10_000;
        while (System.currentTimeMillis() < deadline) {
            try (java.net.Socket ignored = new java.net.Socket("localhost", PORT)) {
                return; // orbd is listening
            } catch (java.io.IOException e) {
                // not ready yet
            }
            Thread.sleep(100);
        }
        throw new IllegalStateException("orbd did not start listening on port " + PORT + " within 10s");
    }

    public void stop() {
        if (process != null && process.isAlive()) {
            process.destroyForcibly();
        }
    }

    public int getPort() {
        return PORT;
    }
}
