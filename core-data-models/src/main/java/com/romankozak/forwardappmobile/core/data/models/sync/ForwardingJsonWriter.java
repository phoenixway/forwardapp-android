package com.romankozak.forwardappmobile.core.data.models.sync;

import com.google.gson.stream.JsonWriter;
import java.io.IOException;
import java.io.Writer;

/** Forwards JSON tokens without buffering them. */
public class ForwardingJsonWriter extends JsonWriter {
    protected final JsonWriter target;

    public ForwardingJsonWriter(JsonWriter target) {
        super(new Writer() {
            @Override public void write(char[] characters, int offset, int count) {
                throw new IllegalStateException("Unforwarded JSON write");
            }
            @Override public void flush() {}
            @Override public void close() {}
        });
        this.target = target;
        setStrictness(target.getStrictness());
        setFormattingStyle(target.getFormattingStyle());
        setHtmlSafe(target.isHtmlSafe());
        setSerializeNulls(target.getSerializeNulls());
    }

    @Override public JsonWriter beginObject() throws IOException { target.beginObject(); return this; }
    @Override public JsonWriter endObject() throws IOException { target.endObject(); return this; }
    @Override public JsonWriter beginArray() throws IOException { target.beginArray(); return this; }
    @Override public JsonWriter endArray() throws IOException { target.endArray(); return this; }
    @Override public JsonWriter name(String name) throws IOException { target.name(name); return this; }
    @Override public JsonWriter value(long value) throws IOException { target.value(value); return this; }
    @Override public JsonWriter value(float value) throws IOException { target.value(value); return this; }
    @Override public JsonWriter value(double value) throws IOException { target.value(value); return this; }
    @Override public JsonWriter value(Number value) throws IOException { target.value(value); return this; }
    @Override public JsonWriter value(String value) throws IOException { target.value(value); return this; }
    @Override public JsonWriter value(boolean value) throws IOException { target.value(value); return this; }
    @Override public JsonWriter value(Boolean value) throws IOException { target.value(value); return this; }
    @Override public JsonWriter nullValue() throws IOException { target.nullValue(); return this; }
    @Override public JsonWriter jsonValue(String value) throws IOException { target.jsonValue(value); return this; }
    @Override public void flush() throws IOException { target.flush(); }
    @Override public void close() throws IOException { target.close(); }
}
