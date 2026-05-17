import org.amalgam.lexilogicserver.model.microservices.gamesettings.SettingsHandler;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import static org.junit.Assert.assertEquals;

public class SettingsHandlerTest {
    @Before
    public void clearPropsBefore() {
        System.clearProperty("GAME_TIME");
        System.clearProperty("QUEUE_TIME");
    }

    @After
    public void clearProps() {
        System.clearProperty("GAME_TIME");
        System.clearProperty("QUEUE_TIME");
    }

    @Test
    public void getGameTime_returnsSystemPropertyWhenSet() {
        System.setProperty("GAME_TIME", "8");
        assertEquals(8, SettingsHandler.getGameTime());
    }

    @Test
    public void getQueueTime_returnsSystemPropertyWhenSet() {
        System.setProperty("QUEUE_TIME", "5");
        assertEquals(5, SettingsHandler.getQueueTime());
    }
}
