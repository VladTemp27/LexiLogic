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
        // orbd starts fast; 2 seconds is reliable on any modern machine
        Thread.sleep(2000);
        if (!process.isAlive()) {
            throw new IllegalStateException("orbd failed to start on port " + PORT);
        }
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
