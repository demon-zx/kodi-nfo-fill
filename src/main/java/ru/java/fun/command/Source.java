package ru.java.fun.command;

public enum Source {
    KP("kp"),
    WIKI("wiki");

    private final String serialized;

    Source(String serialized) {
        this.serialized = serialized;
    }

    public String serialized() {
        return serialized;
    }
}
