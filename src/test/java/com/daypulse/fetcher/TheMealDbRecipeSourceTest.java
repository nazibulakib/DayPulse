package com.daypulse.fetcher;

import com.daypulse.io.JsonStore;
import com.daypulse.io.Vault;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import com.daypulse.model.CookingUnit;
import com.daypulse.model.Ingredient;
import com.daypulse.model.Recipe;

class TheMealDbRecipeSourceTest {

    @TempDir
    Path tempDir;

    @Test
    void normalizesMealDbIngredientsAndMeasuresIntoDomainRecipe() throws Exception {
        String arrabiataJson = Files.readString(
                Path.of("src/test/resources/fixtures/cookshift/themealdb-arrabiata.json"),
                StandardCharsets.UTF_8);

        Clock clock = Clock.fixed(Instant.parse("2026-12-05T12:00:00Z"), ZoneOffset.UTC);
        Vault vault = new Vault(tempDir, new JsonStore(), clock);
        FakeHttpGateway http = new FakeHttpGateway();
        http.stubOk("https://www.themealdb.com/api/json/v1/1/search.php?s=Arrabiata", arrabiataJson);

        TheMealDbRecipeSource source = new TheMealDbRecipeSource(http, vault);
        List<Recipe> results = source.search("Arrabiata");
        assertEquals(1, results.size());

        Recipe r = results.get(0);
        assertEquals("Spicy Arrabiata Penne", r.title());
        assertEquals("Italian", r.area());
        assertEquals(8, r.ingredients().size());

        Ingredient first = r.ingredients().get(0);
        assertEquals(1.0, first.quantity());
        assertEquals(CookingUnit.POUND, first.unit());
        assertEquals("penne rigate", first.name());

        Ingredient oliveOil = r.ingredients().get(1);
        assertEquals(0.25, oliveOil.quantity(), 1e-6);
        assertEquals(CookingUnit.CUP, oliveOil.unit());

        assertFalse(r.steps().isEmpty());
        assertTrue(r.steps().stream().anyMatch(s -> s.durationMinutes() >= 5));

        // Works offline from cached response
        http.setSimulatedOffline(true);
        assertEquals(1, source.search("Arrabiata").size());
    }
}
