package ru.mcrealworld.colorshuffle.stats;

import java.util.UUID;

public class PlayerStats {

    private final UUID uuid;
    private String name;
    private int wins;
    private int games;
    private int roundsSurvived;

    public PlayerStats(UUID uuid, String name, int wins, int games, int roundsSurvived) {
        this.uuid = uuid;
        this.name = name;
        this.wins = wins;
        this.games = games;
        this.roundsSurvived = roundsSurvived;
    }

    public UUID getUuid() { return uuid; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public int getWins() { return wins; }
    public void addWin() { this.wins++; }

    public int getGames() { return games; }
    public void addGame() { this.games++; }

    public int getRoundsSurvived() { return roundsSurvived; }
    public void addRounds(int rounds) { this.roundsSurvived += rounds; }
}
