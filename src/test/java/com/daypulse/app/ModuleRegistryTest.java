package com.daypulse.app;

import com.daypulse.core.DayPulseModule;
import javafx.scene.Group;
import javafx.scene.Node;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ModuleRegistryTest {

    private static final class StubModule extends DayPulseModule {
        int buildCount = 0;
        int showCount = 0;
        int hideCount = 0;

        StubModule(String id, String title) {
            super(id, title, "Stub subtitle", "chip-amber");
        }

        @Override
        public Node createIcon() {
            return new Group();
        }

        @Override
        protected Node buildView() {
            buildCount++;
            return new Group();
        }

        @Override
        public void onShow() {
            showCount++;
        }

        @Override
        public void onHide() {
            hideCount++;
        }
    }

    @Test
    void registersAndFindsModulesInOrder() {
        StubModule pulse = new StubModule("pulse", "Morning Pulse");
        StubModule read = new StubModule("read", "VeriRead");
        ModuleRegistry registry = new ModuleRegistry(List.of(pulse, read));

        assertEquals(2, registry.getModules().size());
        assertSame(pulse, registry.getByIndex(0).orElseThrow());
        assertSame(read, registry.findById("read").orElseThrow());
        assertEquals(1, registry.indexOf(read));
        assertTrue(registry.getByIndex(5).isEmpty());
        assertTrue(registry.findById("missing").isEmpty());
    }

    @Test
    void rejectsDuplicateModuleIds() {
        StubModule first = new StubModule("pulse", "First");
        StubModule second = new StubModule("pulse", "Second");

        assertThrows(IllegalArgumentException.class, () -> new ModuleRegistry(List.of(first, second)));
    }

    @Test
    void cachesBuiltViewAndTracksLifecycleHooks() {
        StubModule module = new StubModule("pulse", "Morning Pulse");
        Node first = module.getView();
        Node second = module.getView();

        assertSame(first, second);
        assertEquals(1, module.buildCount);

        module.onShow();
        module.onHide();
        assertEquals(1, module.showCount);
        assertEquals(1, module.hideCount);
    }
}
