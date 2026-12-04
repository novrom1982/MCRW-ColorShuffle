package ru.mcrealworld.colorshuffle.arena;

public enum FloorMode {
    CARPET_OVER_ICE,
    SOLID_BLOCKS;

    public static FloorMode fromString(String input) {
        if (input == null) return CARPET_OVER_ICE;
        String norm = input.trim().toUpperCase();
        if (norm.equals("ICE") || norm.equals("CARPET") || norm.equals("CARPET_OVER_ICE")) {
            return CARPET_OVER_ICE;
        }
        return SOLID_BLOCKS;
    }
}
