package com.uob.mapandcatch.client;

/** Where the fish bonus gets its pictures from. The rest of the code only knows this interface. */
public interface FishProvider {
    record FishQuestion(String imageUrl, int fish, int chest) {}

    FishQuestion fetch();
}
