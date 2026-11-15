package com.uob.mapandcatch.client.fish;

/** One Fish bonus round: the picture and the correct number of fish and chests in it. */
public record FishQuestion(String imageUrl, int fish, int chest) {}
