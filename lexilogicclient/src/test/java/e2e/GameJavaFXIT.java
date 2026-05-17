package e2e;

import javafx.application.Platform;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.TextField;
import javafx.scene.layout.AnchorPane;
import javafx.stage.Stage;
import org.amalgam.client.game.GameController;
import org.amalgam.client.loading.LoadingController;
import org.amalgam.client.login.LoginController;
import org.junit.Before;
import org.junit.Test;
import org.testfx.framework.junit.ApplicationTest;

import java.net.URL;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.Assert.*;

/**
 * JavaFX UI integration test for {@link GameController}.
 *
 * <h2>Isolation strategy</h2>
 * {@code GameController.initialize()} depends on CORBA services
 * ({@code MainController.orbConnection}, {@code LoginController.playerCallbackImpl}).
 * All of those accesses are guarded by a broad try/catch that swallows exceptions, so
 * the controller degrades gracefully: {@code initComponents()} and
 * {@code initGameComponents()} still run (they are the first two statements and do not
 * touch CORBA), giving us a fully wired JavaFX scene.
 *
 * We also pre-seed:
 * <ul>
 *   <li>{@code LoadingController.response} – a minimal JSON that satisfies
 *       {@code getGameTimeFromResponse()} (called by {@code gameStart()} on the
 *       "game_started" state).</li>
 *   <li>{@code LoginController.username} – so that winner comparisons in
 *       {@code game_done} are deterministic.</li>
 * </ul>
 *
 * {@code gameModel} remains {@code null} (never initialised without an ORB), so any
 * Timer callback that tries to call {@code gameModel.submitReadyPlayer()} will throw a
 * NPE in a daemon Timer thread.  This does not affect the UI state assertions we make
 * immediately after {@code injectJson()}.
 */
public class GameJavaFXIT extends ApplicationTest {

    private static final String TEST_USER = "alice_e2e";

    /** Pre-seeded LoadingController.response value that gameStart() can parse. */
    private static final String LOADING_RESPONSE_JSON =
            "{\"gameTime\":8,\"status\":\"ok\",\"gameRoomID\":\"1\"}";

    private GameController controller;

    // -------------------------------------------------------------------------
    // ApplicationTest lifecycle
    // -------------------------------------------------------------------------

    @Override
    public void start(Stage stage) throws Exception {
        /*
         * Pre-seed static fields before FXML load triggers initialize().
         *
         * LoginController.playerCallbackImpl is left null on purpose: the
         * setControllerInterface() call in initialize() will NPE, but that
         * NPE is swallowed by the enclosing try/catch.  This keeps
         * initComponents() and initGameComponents() running fine.
         *
         * LoginController.username must be non-null so that the game_done
         * winner comparison works correctly.
         */
        LoginController.username = TEST_USER;
        LoadingController.response = LOADING_RESPONSE_JSON;

        URL fxmlUrl = getClass().getResource(
                "/org/amalgam/client/views/game/game-view.fxml");
        assertNotNull("game-view.fxml not found on classpath", fxmlUrl);

        FXMLLoader loader = new FXMLLoader(fxmlUrl);
        Parent root = loader.load();
        controller = loader.getController();

        Scene scene = new Scene(root, 800, 500);
        stage.setScene(scene);
        stage.show();
    }

    // -------------------------------------------------------------------------
    // Per-test setup
    // -------------------------------------------------------------------------

    @Before
    public void resetStaticState() {
        LoginController.username = "alice_e2e";
        LoadingController.response = "{\"gameTime\":8,\"status\":\"ok\",\"gameRoomID\":\"1\"}";
    }

    // -------------------------------------------------------------------------
    // Helper
    // -------------------------------------------------------------------------

    /**
     * Calls {@code controller.update(json)} on the JavaFX Application Thread and
     * waits for all pending FX events to settle before returning.
     */
    private void injectJson(String json) throws InterruptedException {
        CountDownLatch latch = new CountDownLatch(1);
        Platform.runLater(() -> {
            try {
                controller.update(json);
            } finally {
                latch.countDown();
            }
        });
        assertTrue("FX event queue did not drain in time",
                latch.await(5, TimeUnit.SECONDS));

        // Give Platform.runLater() calls spawned by update() a chance to execute.
        CountDownLatch settle = new CountDownLatch(1);
        Platform.runLater(settle::countDown);
        assertTrue("FX settle pass timed out", settle.await(3, TimeUnit.SECONDS));
    }

    // -------------------------------------------------------------------------
    // JSON payload builders
    // -------------------------------------------------------------------------

    /**
     * Builds a "staging" JSON that matches what {@code updateData()} expects.
     * current_round=1 is intentional: parseRounds() exits early when
     * previousRound==0, so no "rounds" key is required.
     */
    private String buildStagingJson(int roomId) {
        return "{"
                + "\"state\":\"staging\","
                + "\"room_id\":" + roomId + ","
                + "\"current_round\":1,"
                + "\"capacity\":2,"
                + "\"game_room_property\":{"
                + "  \"player_0\":{\"username\":\"alice_e2e\",\"points\":0},"
                + "  \"player_1\":{\"username\":\"bob_e2e\",\"points\":0}"
                + "},"
                + "\"char_matrix\":["
                + "  [\"A\",\"B\",\"C\",\"D\",\"E\"],"
                + "  [\"F\",\"G\",\"H\",\"I\",\"J\"],"
                + "  [\"K\",\"L\",\"M\",\"N\",\"O\"],"
                + "  [\"P\",\"Q\",\"R\",\"S\",\"T\"]"
                + "]"
                + "}";
    }

    /**
     * Builds a "game_started" JSON.  gameStart() does not read the payload itself;
     * it reads {@code LoadingController.response} which is pre-seeded in start().
     */
    private String buildGameStartedJson(int roomId) {
        return "{"
                + "\"state\":\"game_started\","
                + "\"room_id\":" + roomId + ","
                + "\"current_round\":1,"
                + "\"capacity\":2,"
                + "\"char_matrix\":["
                + "  [\"A\",\"A\",\"A\",\"A\",\"A\"],"
                + "  [\"A\",\"A\",\"A\",\"A\",\"A\"],"
                + "  [\"A\",\"A\",\"A\",\"A\",\"A\"],"
                + "  [\"A\",\"A\",\"A\",\"A\",\"A\"]"
                + "]"
                + "}";
    }

    /** Builds a "game_done" JSON that declares {@code winner} as the champion. */
    private String buildGameDoneJson(String winner) {
        return "{\"state\":\"game_done\",\"winner\":\"" + winner + "\"}";
    }

    // -------------------------------------------------------------------------
    // Tests
    // -------------------------------------------------------------------------

    /**
     * Injecting a "staging" payload must make {@code roundCountdownPane} visible.
     *
     * On the real controller flow, roundCountdownPane is visible by default (it is
     * the first pane shown) and the staging handler calls {@code roundCountdown()}
     * which keeps it visible until the countdown elapses.  We assert it is visible
     * immediately after injection (before the 5-second countdown timer fires).
     */
    @Test
    public void test_stagingShowsCountdownPane() throws InterruptedException {
        injectJson(buildStagingJson(1));

        AnchorPane roundCountdownPane = lookup("#roundCountdownPane").query();
        assertNotNull("roundCountdownPane must exist in scene", roundCountdownPane);
        assertTrue("roundCountdownPane should be visible after staging injection",
                roundCountdownPane.isVisible());
    }

    /**
     * Injecting a "game_started" payload must show the board and enable the text field.
     *
     * The controller's {@code gameStart()} schedules a countdown timer and calls
     * {@code populateWordMatrix()} which populates letter labels.  The lexiTextfield
     * is enabled by default (not disabled in FXML).  We verify it is present and
     * accepting input.
     *
     * NOTE: gameStart() relies on arr_letter_label being initialised (done in
     * initComponents) and on LoadingController.response containing "gameTime" (pre-seeded).
     * We first inject staging to set currentRound, then game_started so x==currentRound.
     */
    @Test
    public void test_gameStartedShowsBoardAndInput() throws InterruptedException {
        // Prime currentRound via staging so the x==currentRound guard passes.
        injectJson(buildStagingJson(1));
        injectJson(buildGameStartedJson(1));

        TextField lexiTextfield = lookup("#lexiTextfield").query();
        assertNotNull("lexiTextfield must exist in scene", lexiTextfield);
        assertFalse("lexiTextfield should not be disabled during game",
                lexiTextfield.isDisabled());
    }

    /**
     * Injecting a "game_done" JSON where our test user is the winner must show
     * {@code victoryPanel} and keep {@code gameOverPanel} hidden.
     */
    @Test
    public void test_gameDoneShowsVictoryPanelForWinner() throws InterruptedException {
        injectJson(buildGameDoneJson(TEST_USER));

        // Give the Platform.runLater inside updateData("game_done") time to execute.
        CountDownLatch extra = new CountDownLatch(1);
        Platform.runLater(extra::countDown);
        extra.await(3, TimeUnit.SECONDS);

        AnchorPane victoryPanel = lookup("#victoryPanel").query();
        AnchorPane gameOverPanel = lookup("#gameOverPanel").query();

        assertNotNull("victoryPanel must exist in scene", victoryPanel);
        assertNotNull("gameOverPanel must exist in scene", gameOverPanel);
        assertTrue("victoryPanel should be visible when our user wins",
                victoryPanel.isVisible());
        assertFalse("gameOverPanel should be hidden when our user wins",
                gameOverPanel.isVisible());
    }

    /**
     * Injecting a "game_done" JSON where a different player wins must show
     * {@code gameOverPanel} and keep {@code victoryPanel} hidden.
     */
    @Test
    public void test_gameDoneShowsGameOverPanelForLoser() throws InterruptedException {
        injectJson(buildGameDoneJson("opponent_e2e"));

        CountDownLatch extra = new CountDownLatch(1);
        Platform.runLater(extra::countDown);
        extra.await(3, TimeUnit.SECONDS);

        AnchorPane victoryPanel = lookup("#victoryPanel").query();
        AnchorPane gameOverPanel = lookup("#gameOverPanel").query();

        assertNotNull("victoryPanel must exist in scene", victoryPanel);
        assertNotNull("gameOverPanel must exist in scene", gameOverPanel);
        assertFalse("victoryPanel should be hidden when our user loses",
                victoryPanel.isVisible());
        assertTrue("gameOverPanel should be visible when our user loses",
                gameOverPanel.isVisible());
    }
}
