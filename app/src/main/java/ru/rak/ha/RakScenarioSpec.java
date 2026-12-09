package ru.rak.ha;

import org.json.JSONArray;
import org.json.JSONObject;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

/** Native-compiler subset of Integration 1.0.0, not an automation executor. */
final class RakScenarioSpec {
    static final Set<String> NUMERIC = fields("speed", "rpm", "battery_voltage", "fuel_level",
            "temperature", "outside_temperature", "engine_temperature", "odometer");
    static final Set<String> BINARY = fields("ignition", "connection", "guard", "alarm", "driver_door",
            "front_pass_door", "rear_left_door", "rear_right_door", "trunk", "hood");
    private static Set<String> fields(String... keys) {
        return Collections.unmodifiableSet(new HashSet<>(Arrays.asList(keys)));
    }
    private RakScenarioSpec() {}

    static void validate(JSONObject spec) throws Exception {
        exact(spec, "name", "trigger", "conditions", "action");
        name(string(spec, "name"));
        String action = string(spec, "action");
        require("start".equals(action) || "stop".equals(action));
        trigger(spec.getJSONObject("trigger"));
        if (!spec.isNull("conditions")) require(conditions(spec.getJSONObject("conditions"), 0) <= 10);
    }

    static String name(String value) {
        require(value != null && !value.trim().isEmpty() && value.codePointCount(0, value.length()) <= 100);
        for (int i = 0; i < value.length(); i++) require(value.charAt(i) >= 32);
        return value;
    }

    private static void trigger(JSONObject node) throws Exception {
        switch (string(node, "type")) {
            case "time":
                exact(node, "type", "at", "weekdays");
                clock(string(node, "at"));
                weekdays(node.getJSONArray("weekdays"));
                break;
            case "interval":
                exact(node, "type", "minutes", "start", "end", "weekdays");
                integer(node, "minutes", 5, 1440);
                String start = clock(string(node, "start")), end = clock(string(node, "end"));
                require(!start.equals(end));
                weekdays(node.getJSONArray("weekdays"));
                break;
            case "transition":
                exact(node, "type", "field", "from", "to", "hold_seconds");
                require(BINARY.contains(string(node, "field")));
                require(node.get("from") instanceof Boolean && node.get("to") instanceof Boolean
                        && !node.get("from").equals(node.get("to")));
                integer(node, "hold_seconds", 0, 86400);
                break;
            case "threshold":
                exact(node, "type", "field", "direction", "value", "hold_seconds");
                require(NUMERIC.contains(string(node, "field")));
                String direction = string(node, "direction");
                require("above".equals(direction) || "below".equals(direction));
                numeric(node.get("value"));
                integer(node, "hold_seconds", 0, 86400);
                break;
            default: throw invalid();
        }
    }

    private static int conditions(JSONObject node, int depth) throws Exception {
        if (node.has("group")) {
            exact(node, "group", "children");
            String group = string(node, "group");
            require(depth < 2 && ("and".equals(group) || "or".equals(group)));
            JSONArray children = node.getJSONArray("children");
            require(children.length() >= 1 && children.length() <= 10);
            int total = 0;
            for (int i = 0; i < children.length(); i++) {
                total += conditions(children.getJSONObject(i), depth + 1);
                require(total <= 10);
            }
            return total;
        }
        exact(node, "field", "operator", "value");
        String field = string(node, "field"), operator = string(node, "operator");
        if (NUMERIC.contains(field)) {
            require("gt".equals(operator) || "lt".equals(operator));
            numeric(node.get("value"));
        } else {
            require(BINARY.contains(field) && ("eq".equals(operator) || "ne".equals(operator))
                    && node.get("value") instanceof Boolean);
        }
        return 1;
    }

    private static String clock(String value) {
        require(value.matches("(?:[01][0-9]|2[0-3]):[0-5][0-9]"));
        return value;
    }

    private static void weekdays(JSONArray days) throws Exception {
        require(days.length() >= 1 && days.length() <= 7);
        Set<Integer> unique = new HashSet<>();
        for (int i = 0; i < days.length(); i++) {
            Object value = days.get(i);
            require(value instanceof Integer && (Integer)value >= 0 && (Integer)value <= 6);
            require(unique.add((Integer)value));
        }
    }

    private static void integer(JSONObject node, String key, int min, int max) throws Exception {
        Object value = node.get(key);
        require(value instanceof Integer && (Integer)value >= min && (Integer)value <= max);
    }

    private static void numeric(Object value) {
        require(value instanceof Number && Double.isFinite(((Number)value).doubleValue())
                && Math.abs(((Number)value).doubleValue()) <= 1e12);
    }

    private static String string(JSONObject node, String key) throws Exception {
        Object value = node.get(key);
        require(value instanceof String);
        return (String)value;
    }

    private static void exact(JSONObject node, String... keys) {
        require(node != null && node.length() == keys.length);
        for (String key : keys) require(node.has(key));
    }

    private static void require(boolean valid) { if (!valid) throw invalid(); }
    private static IllegalArgumentException invalid() { return new IllegalArgumentException("Unsupported native scenario"); }
}
