/*
 * Decompiled with CFR 0.152.
 */
package dev.valkdz.cdisc.util;

import java.io.IOException;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class Json
implements Iterable<Json> {
    private static final Object NULL = new Object();
    private static final Json MISSING = new Json(null);
    private final Object value;

    private Json(Object value) {
        this.value = value;
    }

    public static Json parse(String text) throws IOException {
        return new Parser(text, false).document();
    }

    public static Json parseLenient(String text) throws IOException {
        return new Parser(text, true).document();
    }

    public static Json object() {
        return new Json(new LinkedHashMap());
    }

    public static Json array() {
        return new Json(new ArrayList());
    }

    public static Json missing() {
        return MISSING;
    }

    public static Json of(Object value) {
        if (value == null) {
            return new Json(NULL);
        }
        if (value instanceof Json) {
            Json json = (Json)value;
            return json;
        }
        if (value instanceof String || value instanceof Boolean) {
            return new Json(value);
        }
        if (value instanceof Integer || value instanceof Long || value instanceof Short || value instanceof Byte) {
            return new Json(((Number)value).longValue());
        }
        if (value instanceof Number) {
            Number number = (Number)value;
            return new Json(number.doubleValue());
        }
        if (value instanceof Map) {
            Map map = (Map)value;
            Json object = Json.object();
            map.forEach((? super K k, ? super V v) -> object.set(String.valueOf(k), Json.of(v)));
            return object;
        }
        if (value instanceof Iterable) {
            Iterable list = (Iterable)value;
            Json array = Json.array();
            list.forEach(v -> array.add(Json.of(v)));
            return array;
        }
        return new Json(value.toString());
    }

    private Map<String, Json> map() {
        return (Map)this.value;
    }

    private List<Json> list() {
        return (List)this.value;
    }

    public boolean isMissing() {
        return this.value == null;
    }

    public boolean isMissingNode() {
        return this.value == null;
    }

    public boolean isNull() {
        return this.value == null || this.value == NULL;
    }

    public boolean isObject() {
        return this.value instanceof Map;
    }

    public boolean isArray() {
        return this.value instanceof List;
    }

    public boolean isTextual() {
        return this.value instanceof String;
    }

    public boolean isNumber() {
        return this.value instanceof Number;
    }

    public boolean isBoolean() {
        return this.value instanceof Boolean;
    }

    public boolean isValueNode() {
        return this.value != null && !this.isObject() && !this.isArray();
    }

    public boolean has(String key) {
        return this.isObject() && this.map().containsKey(key);
    }

    public int size() {
        if (this.isObject()) {
            return this.map().size();
        }
        if (this.isArray()) {
            return this.list().size();
        }
        return 0;
    }

    public boolean isEmpty() {
        return this.size() == 0;
    }

    public Json get(String key) {
        if (!this.isObject()) {
            return MISSING;
        }
        Json found = this.map().get(key);
        return found == null ? MISSING : found;
    }

    public Json path(String key) {
        return this.get(key);
    }

    public Json get(int index) {
        if (!this.isArray() || index < 0 || index >= this.list().size()) {
            return MISSING;
        }
        return this.list().get(index);
    }

    public Json path(int index) {
        return this.get(index);
    }

    public Json index(int index) {
        return this.get(index);
    }

    public List<Json> values() {
        if (this.isArray()) {
            return Collections.unmodifiableList(this.list());
        }
        if (this.isObject()) {
            return List.copyOf(this.map().values());
        }
        return List.of();
    }

    @Override
    public Iterator<Json> iterator() {
        return this.values().iterator();
    }

    public Set<String> keys() {
        return this.isObject() ? Collections.unmodifiableSet(this.map().keySet()) : Set.of();
    }

    public Set<Map.Entry<String, Json>> entries() {
        return this.isObject() ? Collections.unmodifiableMap(this.map()).entrySet() : Set.of();
    }

    public Iterator<Map.Entry<String, Json>> fields() {
        return this.entries().iterator();
    }

    public String text() {
        if (this.isNull()) {
            return null;
        }
        Object object = this.value;
        if (object instanceof String) {
            String s = (String)object;
            return s;
        }
        if (this.value instanceof Long || this.value instanceof Boolean) {
            return this.value.toString();
        }
        object = this.value;
        if (object instanceof Double) {
            Double d = (Double)object;
            return Json.numberText(d);
        }
        return null;
    }

    public String safeText() {
        String text = this.text();
        return text == null ? "" : text;
    }

    public String asText() {
        return this.safeText();
    }

    public String asText(String fallback) {
        String text = this.text();
        return text == null ? fallback : text;
    }

    public long asLong(long fallback) {
        Object object = this.value;
        if (object instanceof Number) {
            Number number = (Number)object;
            return number.longValue();
        }
        object = this.value;
        if (object instanceof Boolean) {
            Boolean b = (Boolean)object;
            return b != false ? 1L : 0L;
        }
        object = this.value;
        if (object instanceof String) {
            String s = (String)object;
            try {
                return new BigDecimal(s.trim()).longValue();
            }
            catch (NumberFormatException e) {
                return fallback;
            }
        }
        return fallback;
    }

    public long asLong() {
        return this.asLong(0L);
    }

    public int asInt(int fallback) {
        return (int)this.asLong(fallback);
    }

    public int asInt() {
        return this.asInt(0);
    }

    public double asDouble(double fallback) {
        Object object = this.value;
        if (object instanceof Number) {
            Number number = (Number)object;
            return number.doubleValue();
        }
        object = this.value;
        if (object instanceof String) {
            String s = (String)object;
            try {
                return Double.parseDouble(s.trim());
            }
            catch (NumberFormatException e) {
                return fallback;
            }
        }
        return fallback;
    }

    public double asDouble() {
        return this.asDouble(0.0);
    }

    public boolean asBoolean(boolean fallback) {
        Object object = this.value;
        if (object instanceof Boolean) {
            Boolean b = (Boolean)object;
            return b;
        }
        object = this.value;
        if (object instanceof Number) {
            Number number = (Number)object;
            return number.doubleValue() != 0.0;
        }
        object = this.value;
        if (object instanceof String) {
            String s = (String)object;
            if (s.trim().equalsIgnoreCase("true")) {
                return true;
            }
            if (s.trim().equalsIgnoreCase("false")) {
                return false;
            }
        }
        return fallback;
    }

    public boolean asBoolean() {
        return this.asBoolean(false);
    }

    public Json set(String key, Json child) {
        this.map().put(key, child == null ? new Json(NULL) : child);
        return this;
    }

    public Json put(String key, String text) {
        return this.set(key, text == null ? new Json(NULL) : new Json(text));
    }

    public Json put(String key, long number) {
        return this.set(key, new Json(number));
    }

    public Json put(String key, double number) {
        return this.set(key, new Json(number));
    }

    public Json put(String key, boolean flag) {
        return this.set(key, new Json(flag));
    }

    public Json setAll(Json other) {
        if (other.isObject()) {
            other.map().forEach(this::set);
        }
        return this;
    }

    public Json putObject(String key) {
        Json child = Json.object();
        this.set(key, child);
        return child;
    }

    public Json putArray(String key) {
        Json child = Json.array();
        this.set(key, child);
        return child;
    }

    public Json remove(String key) {
        if (this.isObject()) {
            this.map().remove(key);
        }
        return this;
    }

    public Json add(Json child) {
        this.list().add(child == null ? new Json(NULL) : child);
        return this;
    }

    public Json add(String text) {
        return this.add(text == null ? null : new Json(text));
    }

    public Json add(long number) {
        return this.add(new Json(number));
    }

    public Json deepCopy() {
        if (this.isObject()) {
            Json copy = Json.object();
            this.map().forEach((? super K k, ? super V v) -> copy.set((String)k, v.deepCopy()));
            return copy;
        }
        if (this.isArray()) {
            Json copy = Json.array();
            this.list().forEach(v -> copy.add(v.deepCopy()));
            return copy;
        }
        return this;
    }

    public Object toJava() {
        if (this.isNull()) {
            return null;
        }
        if (this.isObject()) {
            LinkedHashMap out = new LinkedHashMap();
            this.map().forEach((? super K k, ? super V v) -> out.put(k, v.toJava()));
            return out;
        }
        if (this.isArray()) {
            ArrayList out = new ArrayList();
            this.list().forEach(v -> out.add(v.toJava()));
            return out;
        }
        return this.value;
    }

    public String toString() {
        StringBuilder out = new StringBuilder();
        this.write(out, -1, 0);
        return out.toString();
    }

    public String toPrettyString() {
        StringBuilder out = new StringBuilder();
        this.write(out, 2, 0);
        return out.toString();
    }

    private void write(StringBuilder out, int indent, int depth) {
        if (this.isNull()) {
            out.append("null");
        } else {
            Object object = this.value;
            if (object instanceof String) {
                String s = (String)object;
                Json.quote(out, s);
            } else {
                object = this.value;
                if (object instanceof Double) {
                    Double d = (Double)object;
                    out.append(d.isNaN() || d.isInfinite() ? "null" : Json.numberText(d));
                } else if (this.value instanceof Long || this.value instanceof Boolean) {
                    out.append(this.value);
                } else if (this.isObject()) {
                    if (this.map().isEmpty()) {
                        out.append("{}");
                        return;
                    }
                    out.append('{');
                    boolean first = true;
                    for (Map.Entry<String, Json> entry : this.map().entrySet()) {
                        if (!first) {
                            out.append(',');
                        }
                        first = false;
                        Json.newline(out, indent, depth + 1);
                        Json.quote(out, entry.getKey());
                        out.append(indent < 0 ? ":" : ": ");
                        entry.getValue().write(out, indent, depth + 1);
                    }
                    Json.newline(out, indent, depth);
                    out.append('}');
                } else {
                    if (this.list().isEmpty()) {
                        out.append("[]");
                        return;
                    }
                    out.append('[');
                    boolean first = true;
                    for (Json element : this.list()) {
                        if (!first) {
                            out.append(',');
                        }
                        first = false;
                        Json.newline(out, indent, depth + 1);
                        element.write(out, indent, depth + 1);
                    }
                    Json.newline(out, indent, depth);
                    out.append(']');
                }
            }
        }
    }

    private static void newline(StringBuilder out, int indent, int depth) {
        if (indent < 0) {
            return;
        }
        out.append('\n');
        out.append(" ".repeat(indent * depth));
    }

    private static String numberText(double d) {
        if (d == Math.rint(d) && Math.abs(d) < 1.0E15) {
            return Long.toString((long)d) + ".0";
        }
        return Double.toString(d);
    }

    private static void quote(StringBuilder out, String s) {
        out.append('\"');
        block9: for (int i = 0; i < s.length(); ++i) {
            char c = s.charAt(i);
            switch (c) {
                case '\"': {
                    out.append("\\\"");
                    continue block9;
                }
                case '\\': {
                    out.append("\\\\");
                    continue block9;
                }
                case '\n': {
                    out.append("\\n");
                    continue block9;
                }
                case '\r': {
                    out.append("\\r");
                    continue block9;
                }
                case '\t': {
                    out.append("\\t");
                    continue block9;
                }
                case '\b': {
                    out.append("\\b");
                    continue block9;
                }
                case '\f': {
                    out.append("\\f");
                    continue block9;
                }
                default: {
                    if (c < ' ') {
                        out.append(String.format("\\u%04x", c));
                        continue block9;
                    }
                    out.append(c);
                }
            }
        }
        out.append('\"');
    }

    /*
     * Enabled force condition propagation
     * Lifted jumps to return sites
     */
    public boolean equals(Object other) {
        if (!(other instanceof Json)) return false;
        Json json = (Json)other;
        if (!this.toString().equals(json.toString())) return false;
        return true;
    }

    public int hashCode() {
        return this.toString().hashCode();
    }

    private static final class Parser {
        private static final int MAX_DEPTH = 512;
        private final String text;
        private final boolean lenient;
        private int at;
        private int depth;

        Parser(String text, boolean lenient) {
            this.text = text == null ? "" : text;
            this.lenient = lenient;
        }

        Json document() throws IOException {
            if (!this.text.isEmpty() && this.text.charAt(0) == '\ufeff') {
                this.at = 1;
            }
            Json root = this.value();
            this.skip();
            if (this.at < this.text.length()) {
                throw this.error("unexpected text after the value");
            }
            return root;
        }

        private Json value() throws IOException {
            this.skip();
            if (this.at >= this.text.length()) {
                throw this.error("unexpected end");
            }
            char c = this.text.charAt(this.at);
            if (c == '{' || c == '[') {
                if (++this.depth > 512) {
                    throw this.error("nested too deeply");
                }
                Json nested = c == '{' ? this.object() : this.array();
                --this.depth;
                return nested;
            }
            return switch (c) {
                case '\"' -> new Json(this.string('\"'));
                case '\'' -> {
                    if (!this.lenient) {
                        throw this.error("single quotes");
                    }
                    yield new Json(this.string('\''));
                }
                default -> this.literal();
            };
        }

        private Json object() throws IOException {
            ++this.at;
            Json object = Json.object();
            this.skip();
            if (this.peek('}')) {
                ++this.at;
                return object;
            }
            while (true) {
                String key;
                this.skip();
                if (this.lenient && this.peek('}')) {
                    ++this.at;
                    return object;
                }
                if (this.peek('\"')) {
                    key = this.string('\"');
                } else if (this.lenient && this.peek('\'')) {
                    key = this.string('\'');
                } else {
                    throw this.error("expected a key");
                }
                this.skip();
                this.expect(':');
                object.set(key, this.value());
                this.skip();
                if (!this.peek(',')) break;
                ++this.at;
            }
            this.expect('}');
            return object;
        }

        private Json array() throws IOException {
            ++this.at;
            Json array = Json.array();
            this.skip();
            if (this.peek(']')) {
                ++this.at;
                return array;
            }
            while (true) {
                this.skip();
                if (this.lenient && this.peek(']')) {
                    ++this.at;
                    return array;
                }
                array.add(this.value());
                this.skip();
                if (!this.peek(',')) break;
                ++this.at;
            }
            this.expect(']');
            return array;
        }

        private String string(char quote) throws IOException {
            ++this.at;
            StringBuilder out = new StringBuilder();
            block10: while (this.at < this.text.length()) {
                char c;
                if ((c = this.text.charAt(this.at++)) == quote) {
                    return out.toString();
                }
                if (c != '\\') {
                    out.append(c);
                    continue;
                }
                if (this.at >= this.text.length()) break;
                char e = this.text.charAt(this.at++);
                switch (e) {
                    case 'n': {
                        out.append('\n');
                        continue block10;
                    }
                    case 'r': {
                        out.append('\r');
                        continue block10;
                    }
                    case 't': {
                        out.append('\t');
                        continue block10;
                    }
                    case 'b': {
                        out.append('\b');
                        continue block10;
                    }
                    case 'f': {
                        out.append('\f');
                        continue block10;
                    }
                    case 'u': {
                        if (this.at + 4 > this.text.length()) {
                            throw this.error("short unicode escape");
                        }
                        try {
                            out.append((char)Integer.parseInt(this.text.substring(this.at, this.at + 4), 16));
                        }
                        catch (NumberFormatException ex) {
                            throw this.error("bad unicode escape");
                        }
                        this.at += 4;
                        continue block10;
                    }
                }
                out.append(e);
            }
            throw this.error("unterminated string");
        }

        private Json literal() throws IOException {
            String word;
            int start = this.at;
            while (this.at < this.text.length() && "{}[],: \t\r\n/#".indexOf(this.text.charAt(this.at)) < 0) {
                ++this.at;
            }
            switch (word = this.text.substring(start, this.at)) {
                case "true": {
                    return new Json(Boolean.TRUE);
                }
                case "false": {
                    return new Json(Boolean.FALSE);
                }
                case "null": {
                    return new Json(NULL);
                }
            }
            try {
                if (word.indexOf(46) < 0 && word.indexOf(101) < 0 && word.indexOf(69) < 0) {
                    return new Json(Long.parseLong(word));
                }
                return new Json(Double.parseDouble(word));
            }
            catch (NumberFormatException e) {
                try {
                    return new Json(new BigDecimal(word).doubleValue());
                }
                catch (NumberFormatException again) {
                    throw this.error("unexpected '" + word + "'");
                }
            }
        }

        private void skip() throws IOException {
            while (this.at < this.text.length()) {
                char c = this.text.charAt(this.at);
                if (Character.isWhitespace(c)) {
                    ++this.at;
                    continue;
                }
                if (this.lenient && c == '#') {
                    this.lineComment();
                    continue;
                }
                if (this.lenient && c == '/' && this.at + 1 < this.text.length() && this.text.charAt(this.at + 1) == '/') {
                    this.lineComment();
                    continue;
                }
                if (this.lenient && c == '/' && this.at + 1 < this.text.length() && this.text.charAt(this.at + 1) == '*') {
                    int end = this.text.indexOf("*/", this.at + 2);
                    if (end < 0) {
                        throw this.error("unterminated comment");
                    }
                    this.at = end + 2;
                    continue;
                }
                return;
            }
        }

        private void lineComment() {
            while (this.at < this.text.length() && this.text.charAt(this.at) != '\n') {
                ++this.at;
            }
        }

        private boolean peek(char c) {
            return this.at < this.text.length() && this.text.charAt(this.at) == c;
        }

        private void expect(char c) throws IOException {
            if (!this.peek(c)) {
                throw this.error("expected '" + c + "'");
            }
            ++this.at;
        }

        private IOException error(String what) {
            int line = 1;
            int column = 1;
            for (int i = 0; i < Math.min(this.at, this.text.length()); ++i) {
                if (this.text.charAt(i) == '\n') {
                    ++line;
                    column = 1;
                    continue;
                }
                ++column;
            }
            return new IOException("Invalid JSON: " + what + " at line " + line + ", column " + column);
        }
    }
}

