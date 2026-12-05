package com.daypulse.data;

import com.daypulse.util.VaultException;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import com.google.gson.TypeAdapter;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import com.google.gson.stream.JsonWriter;

import java.io.IOException;
import java.lang.reflect.Type;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;

/**
 * Thread-safe JSON serialization helper backed by Gson with explicit {@code java.time}
 * type adapters so Java records and dates serialize cleanly without reflection hacks.
 */
public final class JsonStore {

    private final Gson gson;

    public JsonStore() {
        this.gson = new GsonBuilder()
                .setPrettyPrinting()
                .registerTypeAdapter(Instant.class, stringAdapter(Instant::toString, Instant::parse))
                .registerTypeAdapter(LocalDate.class, stringAdapter(LocalDate::toString, LocalDate::parse))
                .registerTypeAdapter(LocalDateTime.class, stringAdapter(LocalDateTime::toString, LocalDateTime::parse))
                .registerTypeAdapter(LocalTime.class, stringAdapter(LocalTime::toString, LocalTime::parse))
                .registerTypeAdapter(ZoneId.class, stringAdapter(ZoneId::getId, ZoneId::of))
                .create();
    }

    public String toJson(Object value) {
        return gson.toJson(value);
    }

    public <T> T fromJson(String json, Type type) throws VaultException {
        if (json == null || json.isBlank()) {
            throw new VaultException("JSON content was empty.");
        }
        try {
            T parsed = gson.fromJson(json, type);
            if (parsed == null) {
                throw new VaultException("JSON parsed to null.");
            }
            return parsed;
        } catch (JsonParseException | IllegalArgumentException ex) {
            throw new VaultException("Corrupt JSON format: " + ex.getMessage(), ex);
        }
    }

    public <T> T read(Path path, Type type) throws VaultException {
        String raw = AtomicFiles.readString(path);
        return fromJson(raw, type);
    }

    public void write(Path path, Object value) throws VaultException {
        AtomicFiles.writeAtomic(path, toJson(value));
    }

    private static <T> TypeAdapter<T> stringAdapter(
            java.util.function.Function<T, String> serializer,
            java.util.function.Function<String, T> deserializer) {
        return new TypeAdapter<>() {
            @Override
            public void write(JsonWriter out, T value) throws IOException {
                if (value == null) {
                    out.nullValue();
                } else {
                    out.value(serializer.apply(value));
                }
            }

            @Override
            public T read(JsonReader in) throws IOException {
                if (in.peek() == JsonToken.NULL) {
                    in.nextNull();
                    return null;
                }
                return deserializer.apply(in.nextString());
            }
        };
    }
}
