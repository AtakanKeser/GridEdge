package com.gridedge;

import java.util.HashMap;
import java.util.Map;

/** Minimal parser for {@code --name value} command-line arguments. */
final class CommandLine {

    private final Map<String, String> values;

    private CommandLine(Map<String, String> values) {
        this.values = values;
    }

    static CommandLine parse(String[] args) {
        Map<String, String> values = new HashMap<>();
        for (int i = 0; i < args.length; i += 2) {
            if (!args[i].startsWith("--") || i + 1 >= args.length) {
                throw new IllegalArgumentException("expected '--name value' pairs, got: " + String.join(" ", args));
            }
            values.put(args[i].substring(2), args[i + 1]);
        }
        return new CommandLine(values);
    }

    long getLong(String name, long defaultValue) {
        String value = values.get(name);
        return value == null ? defaultValue : Long.parseLong(value.replace("_", ""));
    }

    String getString(String name, String defaultValue) {
        return values.getOrDefault(name, defaultValue);
    }
}
