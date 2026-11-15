package com.uob.mapandcatch.client.geo;

/** Finds where an IP address is. The rest of the code only knows this interface, so the service behind it can change. */
public interface GeoLocator {
    Location locate(String ip);
}
