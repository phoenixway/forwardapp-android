package com.romankozak.forwardappmobile.core.data.models.sync;

import com.google.gson.stream.JsonWriter;
import java.io.IOException;

/** Substitutes the top-level version token while Gson streams the other fields. */
final class SubjectConversionGenerationWriter extends ForwardingJsonWriter {
    private final String generation;
    private int depth;
    private boolean writingVersion;
    private boolean emittedVersion;

    SubjectConversionGenerationWriter(JsonWriter target, String generation) {
        super(target);
        this.generation = generation;
    }

    boolean getEmittedVersion() {
        return emittedVersion;
    }

    @Override public JsonWriter beginObject() throws IOException {
        target.beginObject();
        depth++;
        return this;
    }

    @Override public JsonWriter endObject() throws IOException {
        target.endObject();
        depth--;
        return this;
    }

    @Override public JsonWriter beginArray() throws IOException {
        target.beginArray();
        depth++;
        return this;
    }

    @Override public JsonWriter endArray() throws IOException {
        target.endArray();
        depth--;
        return this;
    }

    @Override public JsonWriter name(String name) throws IOException {
        writingVersion = depth == 1 && name.equals("snapshotVersion");
        if (!writingVersion) target.name(name);
        return this;
    }

    private JsonWriter writeNumber(Number value) throws IOException {
        if (writingVersion) {
            if (emittedVersion) throw new IllegalStateException("Duplicate snapshot version during export");
            target.name("snapshotVersion").value(generation);
            target.name("canonicalSnapshotBaseVersion").value(value);
            writingVersion = false;
            emittedVersion = true;
        } else {
            target.value(value);
        }
        return this;
    }

    @Override public JsonWriter value(long value) throws IOException { return writeNumber(value); }
    @Override public JsonWriter value(float value) throws IOException { return writeNumber(value); }
    @Override public JsonWriter value(double value) throws IOException { return writeNumber(value); }
    @Override public JsonWriter value(Number value) throws IOException {
        return value == null ? nullValue() : writeNumber(value);
    }

}
