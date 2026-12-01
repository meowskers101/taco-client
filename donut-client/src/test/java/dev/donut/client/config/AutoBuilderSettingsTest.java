package dev.donut.client.config;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class AutoBuilderSettingsTest {
    @TempDir Path directory;

    @Test void preferencesPersistWithoutSavingBuildActivationOrPosition() throws IOException {
        Path path = directory.resolve("donut.json");
        ClientConfig config = new ClientConfig();
        config.autoBuilder.favorite = true;
        config.autoBuilder.previewOpacity = .53;
        config.autoBuilder.spectreCreative = false;
        config.autoBuilder.placeInAir = false;
        config.autoBuilder.scaffoldTower = false;
        config.autoBuilder.withdrawFromStorage = false;
        config.autoBuilder.muteWhileBuilding = false;
        config.autoBuilder.useBaritone = false;
        config.autoBuilder.baritoneBuilds = false;
        config.autoBuilder.donutSmpMode = true;
        config.autoBuilder.auctionMaxPrice = 4200;
        config.autoBuilder.auctionCommand = "ah find %s";
        config.autoBuilder.donutSmpOrders = true;
        config.autoBuilder.auctionOrderCommand = "ah buyorder %s %q %p";
        config.autoBuilder.auctionOrderMarkup = 12;
        config.autoBuilder.auctionOrderQuantity = 32;
        ConfigStore store = new ConfigStore(path);
        store.save(config);
        ClientConfig loaded = store.load();
        assertTrue(loaded.autoBuilder.favorite);
        assertEquals(.53, loaded.autoBuilder.previewOpacity);
        var saved = JsonParser.parseString(Files.readString(path)).getAsJsonObject().getAsJsonObject("autoBuilder");
        assertEquals(16, saved.size(), "Only preferences may persist in client settings; saved plans are separate");
        assertFalse(loaded.autoBuilder.placeInAir);
        assertFalse(loaded.autoBuilder.scaffoldTower);
        assertFalse(loaded.autoBuilder.withdrawFromStorage);
        assertFalse(loaded.autoBuilder.muteWhileBuilding);
        assertFalse(loaded.autoBuilder.useBaritone);
        assertFalse(loaded.autoBuilder.baritoneBuilds);
        assertTrue(loaded.autoBuilder.donutSmpMode);
        assertEquals(4200, loaded.autoBuilder.auctionMaxPrice);
        assertEquals("ah find %s", loaded.autoBuilder.auctionCommand);
        assertTrue(loaded.autoBuilder.donutSmpOrders);
        assertEquals("ah buyorder %s %q %p", loaded.autoBuilder.auctionOrderCommand);
        assertEquals(12, loaded.autoBuilder.auctionOrderMarkup);
        assertEquals(32, loaded.autoBuilder.auctionOrderQuantity);
        assertFalse(loaded.autoBuilder.spectreCreative);
        assertFalse(saved.has("enabled"));
        assertFalse(saved.has("origin"));
    }

    @Test void existingAndNullConfigurationsRestoreUsablePreferences() throws IOException {
        Path path = directory.resolve("donut.json");
        for (String json : new String[]{"{}", "{\"autoBuilder\":null}"}) {
            Files.writeString(path, json);
            AutoBuilderSettings settings = new ConfigStore(path).load().autoBuilder;
            assertNotNull(settings);
            assertFalse(settings.favorite);
            assertEquals(.28, settings.previewOpacity);
            assertTrue(settings.spectreCreative);
            assertTrue(settings.placeInAir);
            assertTrue(settings.scaffoldTower);
            assertTrue(settings.withdrawFromStorage);
            assertTrue(settings.muteWhileBuilding);
            assertTrue(settings.useBaritone);
            assertTrue(settings.baritoneBuilds);
            assertFalse(settings.donutSmpMode);
            assertEquals(100000, settings.auctionMaxPrice);
            assertEquals("ah search %s", settings.auctionCommand);
            assertTrue(settings.donutSmpOrders);
            assertEquals("ah order %s %q %p", settings.auctionOrderCommand);
            assertEquals(5, settings.auctionOrderMarkup);
            assertEquals(16, settings.auctionOrderQuantity);
        }
    }

    @Test void invalidOpacityCannotBreakSavingOrHideTheGhostCompletely() throws IOException {
        Path path = directory.resolve("donut.json");
        for (double value : new double[]{Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY}) {
            ClientConfig config = new ClientConfig();
            config.autoBuilder.previewOpacity = value;
            new ConfigStore(path).save(config);
            assertEquals(.28, new ConfigStore(path).load().autoBuilder.previewOpacity);
        }
        Files.writeString(path, "{\"autoBuilder\":{\"previewOpacity\":-12}}");
        assertEquals(.08, new ConfigStore(path).load().autoBuilder.previewOpacity);
        Files.writeString(path, "{\"autoBuilder\":{\"previewOpacity\":12}}");
        assertEquals(.8, new ConfigStore(path).load().autoBuilder.previewOpacity);
    }
}
