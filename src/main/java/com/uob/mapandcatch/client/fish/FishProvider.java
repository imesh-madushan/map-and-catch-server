package com.uob.mapandcatch.client.fish;

/** Where the fish bonus gets its pictures from. The rest of the code only knows this interface. */
public interface FishProvider {
    FishQuestion fetch();
}
