package com.daypulse.io;

import com.daypulse.exception.VaultException;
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
                .registerTypeAdapter(Instant.class, new TypeAdapter<Instant>() {
                    @Override
                    public void write(JsonWriter out, Instant value) throws IOException {
                        if (value == null) {
                            out.nullValue();
                        } else {
                            out.value(value.toString());
                        }
                    }

                    @Override
                    public Instant read(JsonReader in) throws IOException {
                        if (in.peek() == com.google.gson.stream.JsonToken.NULL) {
                            in.nextNull();
                            return null;
                        }
                        return Instant.parse(in.nextString());
                    }
                })
                .registerTypeAdapter(LocalDate.class, new TypeAdapter<LocalDate>() {
                    @Override
                    public void write(JsonWriter out, LocalDate value) throws IOException {
                        if (value == null) {
                            out.nullValue();
                        } else {
                            out.value(value.toString());
                        }
                    }

                    @Override
                    public LocalDate read(JsonReader in) throws IOException {
                        if (in.peek() == com.google.gson.stream.JsonToken.NULL) {
                            in.nextNull();
                            return null;
                        }
                        return LocalDate.parse(in.nextString());
                    }
                })
                .registerTypeAdapter(LocalDateTime.class, new TypeAdapter<LocalDateTime>() {
                    @Override
                    public void write(JsonWriter out, LocalDateTime value) throws IOException {
                        if (value == null) {
                            out.nullValue();
                        } else {
                            out.value(value.toString());
                        }
                    }

                    @Override
                    public LocalDateTime read(JsonReader in) throws IOException {
                        if (in.peek() == com.google.gson.stream.JsonToken.NULL) {
                            in.nextNull();
                            return null;
                        }
                        return LocalDateTime.parse(in.nextString());
                    }
                })
                .registerTypeAdapter(LocalTime.class, new TypeAdapter<LocalTime>() {
                    @Override
                    public void write(JsonWriter out, LocalTime value) throws IOException {
                        if (value == null) {
                            out.nullValue();
                        } else {
                            out.value(value.toString());
                        }
                    }

                    @Override
                    public LocalTime read(JsonReader in) throws IOException {
                        if (in.peek() == com.google.gson.stream.JsonToken.NULL) {
                            in.nextNull();
                            return null;
                        }
                        return LocalTime.parse(in.nextString());
                    }
                })
                .registerTypeAdapter(ZoneId.class, new TypeAdapter<ZoneId>() {
                    @Override
                    public void write(JsonWriter out, ZoneId value) throws IOException {
                        if (value == null) {
                            out.nullValue();
                        } else {
                            out.value(value.getId());
                        }
                    }

                    @Override
                    public ZoneId read(JsonReader in) throws IOException {
                        if (in.peek() == com.google.gson.stream.JsonToken.NULL) {
                            in.nextNull();
                            return null;
                        }
                        return ZoneId.of(in.nextString());
                    }
                })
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
}
