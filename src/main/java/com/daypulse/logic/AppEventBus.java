package com.daypulse.logic;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;
import com.daypulse.interfaces.DayPulseEvent;

/**
 * Thread-safe Observer event bus connecting workspaces, the streak tracker,
 * and the Daily Digest without tight coupling.
 */
public class AppEventBus {

    private static final Logger LOG = Logger.getLogger(AppEventBus.class.getName());

    private final Map<Class<?>, List<Consumer<?>>> listeners = new ConcurrentHashMap<>();

    public <E extends DayPulseEvent> AutoCloseable subscribe(Class<E> eventType, Consumer<E> handler) {
        List<Consumer<?>> list = listeners.get(eventType);
        if (list == null) {
            List<Consumer<?>> fresh = new CopyOnWriteArrayList<>();
            List<Consumer<?>> existing = listeners.putIfAbsent(eventType, fresh);
            if (existing != null) {
                list = existing;
            } else {
                list = fresh;
            }
        }
        final List<Consumer<?>> targetList = list;
        targetList.add(handler);
        return new AutoCloseable() {
            @Override
            public void close() {
                targetList.remove(handler);
            }
        };
    }

    @SuppressWarnings("unchecked")
    public <E extends DayPulseEvent> void publish(E event) {
        if (event == null) {
            return;
        }
        List<Consumer<?>> handlers = listeners.get(event.getClass());
        if (handlers == null || handlers.isEmpty()) {
            return;
        }
        for (Consumer<?> rawHandler : handlers) {
            try {
                ((Consumer<E>) rawHandler).accept(event);
            } catch (Exception ex) {
                LOG.log(Level.WARNING, "Event subscriber failed on " + event.getClass().getSimpleName(), ex);
            }
        }
    }
}
