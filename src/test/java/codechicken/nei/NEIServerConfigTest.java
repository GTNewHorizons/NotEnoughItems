package codechicken.nei;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.util.Collections;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import codechicken.lib.config.ConfigFile;

public class NEIServerConfigTest {

    @TempDir
    File dir;

    @BeforeEach
    void setUp() {
        NEIActions.init();
        NEIServerConfig.serverConfig = new ConfigFile(new File(dir, "server.cfg"));
        NEIServerConfig.serverConfig.getTag("permissions.time").setDefaultValue("CONSOLE, OP");
        NEIServerConfig.serverConfig.getTag("permissions.autocraft").setDefaultValue("ALL");
    }

    @Test
    void checksConfiguredPermissions() {
        assertTrue(NEIServerConfig.canPlayerPerformAction("CONSOLE", "dawn"));
        assertTrue(NEIServerConfig.canPlayerPerformAction("Other", "autocraft"));
        assertFalse(NEIServerConfig.canPlayerPerformAction("CONSOLE", "unknown"));
        assertFalse(NEIServerConfig.serverConfig.containsTag("permissions.unknown"));
        // Tag exists but has no value of its own
        assertEquals(Collections.singleton(""), NEIServerConfig.getPlayerList("permissions"));
    }

    @Test
    void addsPlayerToPermission() {
        NEIServerConfig.addPlayerToList("CONSOLE", "permissions.heal");
        assertTrue(NEIServerConfig.canPlayerPerformAction("CONSOLE", "heal"));
    }
}
