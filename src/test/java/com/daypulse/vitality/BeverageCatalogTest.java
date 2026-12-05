package com.daypulse.vitality;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class BeverageCatalogTest {

    @TempDir
    Path tempDir;

    @Test
    void loadsPolymorphicBeverageHierarchyFromBundledCatalog() {
        BeverageCatalog catalog = new BeverageCatalog(tempDir);
        List<Beverage> beverages = catalog.loadCatalog();

        assertEquals(5, beverages.size());
        assertInstanceOf(Tea.class, beverages.get(0));
        assertInstanceOf(Espresso.class, beverages.get(1));
        assertInstanceOf(IcedCoffee.class, beverages.get(2));
        assertInstanceOf(EnergyDrink.class, beverages.get(3));
        assertInstanceOf(CustomDrink.class, beverages.get(4));
        assertTrue(Files.exists(tempDir.resolve("beverages.json")));

        Beverage tweaked = beverages.get(1).withCaffeineMg(90.0);
        assertInstanceOf(Espresso.class, tweaked);
        assertEquals(90.0, tweaked.getDefaultCaffeineMg());
    }
}
