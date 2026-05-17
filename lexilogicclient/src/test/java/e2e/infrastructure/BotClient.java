package e2e.infrastructure;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.amalgam.ControllerException.InvalidRequestException;
import org.amalgam.UIControllers.PlayerCallbackPOA;

import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

public class BotClient extends PlayerCallbackPOA {

    private String usernameValue;
    private int lastRoomId = -1;
    final BlockingQueue<String> stateQueue = new LinkedBlockingQueue<>();

    public BotClient(String username) {
        this.usernameValue = username;
    }

    @Override
    public String username() {
        return usernameValue;
    }

    @Override
    public void username(String newUsername) {
        this.usernameValue = newUsername;
    }

    @Override
    public void uiCall(String jsonString) throws InvalidRequestException {
        try {
            JsonObject obj = JsonParser.parseString(jsonString).getAsJsonObject();
            if (obj.has("state")) {
                stateQueue.put(obj.get("state").getAsString());
            }
            if (obj.has("room_id")) {
                lastRoomId = obj.get("room_id").getAsInt();
            }
        } catch (InterruptedException e) {
            System.err.println("BotClient(" + usernameValue + ") interrupted while enqueuing state — state dropped");
            Thread.currentThread().interrupt();
        } catch (Exception e) {
            System.err.println("BotClient(" + usernameValue + ") uiCall parse error: " + e.getMessage());
        }
    }

    public String awaitState(String expected, int timeoutSeconds) throws InterruptedException {
        long deadlineMs = System.currentTimeMillis() + (long) timeoutSeconds * 1000;
        while (true) {
            long remaining = deadlineMs - System.currentTimeMillis();
            if (remaining <= 0) {
                throw new AssertionError(
                    "BotClient(" + usernameValue + "): state '" + expected +
                    "' not received within " + timeoutSeconds + "s. Queue: " + stateQueue);
            }
            String state = stateQueue.poll(remaining, TimeUnit.MILLISECONDS);
            if (state == null) {
                throw new AssertionError(
                    "BotClient(" + usernameValue + "): state '" + expected +
                    "' not received within " + timeoutSeconds + "s");
            }
            System.out.println("BotClient(" + usernameValue + ") received state: " + state);
            if (expected.equals(state)) return state;
        }
    }

    public int getLastRoomId() {
        return lastRoomId;
    }

    public void clearQueue() {
        stateQueue.clear();
    }

    /** Non-blocking peek: returns the next state if one arrives within the timeout, or null. */
    public String pollState(long timeout, TimeUnit unit) throws InterruptedException {
        return stateQueue.poll(timeout, unit);
    }
}
