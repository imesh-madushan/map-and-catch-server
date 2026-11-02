package com.uob.mapandcatch.config;

import jakarta.validation.constraints.NotBlank;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/** The address of the IP location service, for example https://json.geoiplookup.io */
@Validated
@ConfigurationProperties("mapandcatch.geoip")
public record GeoIpProperties(@NotBlank String baseUrl) {}
