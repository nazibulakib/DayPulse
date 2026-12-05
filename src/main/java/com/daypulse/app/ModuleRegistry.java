package com.daypulse.app;

import com.daypulse.core.DayPulseModule;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Ordered registry of workspace modules managed polymorphically by the shell.
 */
public class ModuleRegistry {

    private final List<DayPulseModule> modules = new ArrayList<>();
    private final Map<String, DayPulseModule> byId = new LinkedHashMap<>();

    public ModuleRegistry(List<DayPulseModule> initialModules) {
        for (DayPulseModule module : initialModules) {
            register(module);
        }
    }

    public final void register(DayPulseModule module) {
        if (byId.containsKey(module.getId())) {
            throw new IllegalArgumentException("Duplicate module id: " + module.getId());
        }
        modules.add(module);
        byId.put(module.getId(), module);
    }

    public List<DayPulseModule> getModules() {
        return Collections.unmodifiableList(modules);
    }

    public Optional<DayPulseModule> findById(String id) {
        return Optional.ofNullable(byId.get(id));
    }

    public Optional<DayPulseModule> getByIndex(int index) {
        if (index < 0 || index >= modules.size()) {
            return Optional.empty();
        }
        return Optional.of(modules.get(index));
    }

    public int indexOf(DayPulseModule module) {
        return modules.indexOf(module);
    }
}
