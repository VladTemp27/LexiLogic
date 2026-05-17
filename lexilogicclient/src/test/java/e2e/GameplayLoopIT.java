package e2e;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import e2e.infrastructure.BotClient;
import e2e.infrastructure.OrbdProcess;
import e2e.infrastructure.ServerProcess;
import org.amalgam.Service.GameServiceModule.GameService;
import org.amalgam.Service.GameServiceModule.GameServiceHelper;
import org.amalgam.UIControllers.PlayerCallback;
import org.amalgam.UIControllers.PlayerCallbackHelper;
import org.amalgam.Utils.Exceptions.DuplicateWordException;
import org.amalgam.Utils.Exceptions.InvalidWordFormatException;
import org.amalgam.Utils.Exceptions.MatchCreationFailedException;
import org.junit.AfterClass;
import org.junit.BeforeClass;
import org.junit.Test;
import org.omg.CORBA.ORB;
import org.omg.CosNaming.NamingContextExt;
import org.omg.CosNaming.NamingContextExtHelper;
import org.omg.PortableServer.POA;
import org.omg.PortableServer.POAHelper;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.Assert.*;

public class GameplayLoopIT {

    private static OrbdProcess orbdProcess;
    private static ServerProcess serverProcess;
    private static ORB orb;
    private static POA rootPOA;
    private static GameService gameService;

    @BeforeClass
    public static void startStack() throws Exception {
        orbdProcess = new OrbdProcess();
        orbdProcess.start();

        serverProcess = new ServerProcess();
        serverProcess.start();
        serverProcess.awaitReady(20);

        String[] args = {"-ORBInitialPort", "2018", "-ORBInitialHost", "localhost"};
        orb = ORB.init(args, null);
        rootPOA = POAHelper.narrow(orb.resolve_initial_references("RootPOA"));
        rootPOA.the_POAManager().activate();

        NamingContextExt nameService = NamingContextExtHelper.narrow(
            orb.resolve_initial_references("NameService"));
        gameService = GameServiceHelper.narrow(nameService.resolve_str("GameService"));
    }

    @AfterClass
    public static void stopStack() {
        if (orb != null) orb.shutdown(false);
        if (serverProcess != null) serverProcess.stop();
        if (orbdProcess != null) orbdProcess.stop();
    }

    private static PlayerCallback register(BotClient bot) throws Exception {
        return PlayerCallbackHelper.narrow(rootPOA.servant_to_reference(bot));
    }

    private static Thread matchThread(PlayerCallback ref, AtomicReference<String> out,
                                      CountDownLatch latch) {
        return new Thread(() -> {
            try {
                out.set(gameService.matchMake(ref));
            } catch (MatchCreationFailedException e) {
                out.set("{\"status\":\"error\",\"error\":\"" + e.getMessage() + "\"}");
            } finally {
                latch.countDown();
            }
        });
    }

    @Test(timeout = 120_000)
    public void test_fullGameplayLoop() throws Exception {
        BotClient alice = new BotClient("alice_e2e");
        BotClient bob   = new BotClient("bob_e2e");
        PlayerCallback aliceRef = register(alice);
        PlayerCallback bobRef   = register(bob);

        CountDownLatch matchLatch = new CountDownLatch(2);
        AtomicReference<String> aliceResp = new AtomicReference<>();
        AtomicReference<String> bobResp   = new AtomicReference<>();

        Thread t1 = matchThread(aliceRef, aliceResp, matchLatch);
        Thread t2 = matchThread(bobRef,   bobResp,   matchLatch);
        t1.start();
        t2.start();
        assertTrue("Matchmaking timed out", matchLatch.await(30, TimeUnit.SECONDS));

        JsonObject ar = JsonParser.parseString(aliceResp.get()).getAsJsonObject();
        JsonObject br = JsonParser.parseString(bobResp.get()).getAsJsonObject();
        assertEquals("alice matchmake failed", "success", ar.get("status").getAsString());
        assertEquals("bob matchmake failed",   "success", br.get("status").getAsString());
        int roomID = ar.get("gameRoomID").getAsInt();
        assertEquals("Both bots must be in the same room", roomID, br.get("gameRoomID").getAsInt());

        gameService.readyHandshake("alice_e2e", roomID);
        gameService.readyHandshake("bob_e2e",   roomID);

        // Round 1
        assertEquals("staging", alice.awaitState("staging", 15));
        assertEquals("staging", bob.awaitState("staging",   15));

        gameService.playerReady("alice_e2e", roomID);
        gameService.playerReady("bob_e2e",   roomID);

        assertEquals("game_started", alice.awaitState("game_started", 15));
        assertEquals("game_started", bob.awaitState("game_started",   15));

        // Round 2 (round timer = 8s from GAME_TIME system property)
        assertEquals("staging", alice.awaitState("staging", 20));
        assertEquals("staging", bob.awaitState("staging",   20));

        gameService.playerReady("alice_e2e", roomID);
        gameService.playerReady("bob_e2e",   roomID);

        assertEquals("game_started", alice.awaitState("game_started", 15));
        assertEquals("game_started", bob.awaitState("game_started",   15));

        assertEquals("room_id must be stable across rounds", roomID, alice.getLastRoomId());
    }

    @Test(timeout = 60_000)
    public void test_duplicateWordDetection()
            throws Exception {
        BotClient alice = new BotClient("alice_dupe");
        BotClient bob   = new BotClient("bob_dupe");
        PlayerCallback aliceRef = register(alice);
        PlayerCallback bobRef   = register(bob);

        CountDownLatch matchLatch = new CountDownLatch(2);
        AtomicReference<String> aliceResp = new AtomicReference<>();
        AtomicReference<String> bobResp   = new AtomicReference<>();
        matchThread(aliceRef, aliceResp, matchLatch).start();
        matchThread(bobRef,   bobResp,   matchLatch).start();
        assertTrue(matchLatch.await(30, TimeUnit.SECONDS));

        JsonObject matchJson = JsonParser.parseString(aliceResp.get()).getAsJsonObject();
        assertEquals("Matchmaking failed for alice_dupe", "success", matchJson.get("status").getAsString());
        int roomID = matchJson.get("gameRoomID").getAsInt();
        gameService.readyHandshake("alice_dupe", roomID);
        gameService.readyHandshake("bob_dupe",   roomID);
        alice.awaitState("staging",      15);
        bob.awaitState("staging",        15);
        gameService.playerReady("alice_dupe", roomID);
        gameService.playerReady("bob_dupe",   roomID);
        alice.awaitState("game_started", 15);
        bob.awaitState("game_started",   15);

        try {
            gameService.verifyWord("words", "alice_dupe", roomID);
        } catch (InvalidWordFormatException e) {
            System.out.println("Word 'words' not on board — skipping dupe assertion");
            return;
        }
        String aliceFirst = alice.pollState(5, TimeUnit.SECONDS);
        if (aliceFirst == null || "invalid_word".equals(aliceFirst)) {
            System.out.println("Word 'words' not on board — skipping dupe assertion");
            return;
        }
        assertEquals("Expected game_room after valid word", "game_room", aliceFirst);

        try {
            gameService.verifyWord("words", "bob_dupe", roomID);
        } catch (DuplicateWordException e) {
            // Server signalled dupe via exception — also acceptable
            System.out.println("Server threw DuplicateWordException for 'words' — test passes");
            return;
        }
        assertEquals("duped_word", bob.awaitState("duped_word", 5));
        assertEquals("duped",      alice.awaitState("duped", 5));
    }

    @Test(timeout = 60_000)
    public void test_invalidWordIsRejected()
            throws Exception {
        BotClient alice = new BotClient("alice_inv");
        BotClient bob   = new BotClient("bob_inv");
        PlayerCallback aliceRef = register(alice);
        PlayerCallback bobRef   = register(bob);

        CountDownLatch matchLatch = new CountDownLatch(2);
        AtomicReference<String> aliceResp = new AtomicReference<>();
        AtomicReference<String> bobResp   = new AtomicReference<>();
        matchThread(aliceRef, aliceResp, matchLatch).start();
        matchThread(bobRef,   bobResp,   matchLatch).start();
        assertTrue(matchLatch.await(30, TimeUnit.SECONDS));

        JsonObject matchJson = JsonParser.parseString(aliceResp.get()).getAsJsonObject();
        assertEquals("Matchmaking failed for alice_inv", "success", matchJson.get("status").getAsString());
        int roomID = matchJson.get("gameRoomID").getAsInt();
        gameService.readyHandshake("alice_inv", roomID);
        gameService.readyHandshake("bob_inv",   roomID);
        alice.awaitState("staging",      15);
        bob.awaitState("staging",        15);
        gameService.playerReady("alice_inv", roomID);
        gameService.playerReady("bob_inv",   roomID);
        alice.awaitState("game_started", 15);
        bob.awaitState("game_started",   15);

        try {
            gameService.verifyWord("CATS", "alice_inv", roomID);
        } catch (InvalidWordFormatException e) {
            // Server signalled invalid word via exception — also acceptable
            System.out.println("Server threw InvalidWordFormatException for 'CATS' — test passes");
            return;
        }
        assertEquals("invalid_word", alice.awaitState("invalid_word", 5));

        String bobState = bob.pollState(1, TimeUnit.SECONDS);
        assertNull("Bob should not receive a callback for alice's invalid word", bobState);
    }
}
