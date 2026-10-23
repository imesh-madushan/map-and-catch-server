package com.uob.mapandcatch.controller;

import com.uob.mapandcatch.dto.ApiDtos;
import com.uob.mapandcatch.service.AuthService;

import jakarta.validation.Valid;

import lombok.RequiredArgsConstructor;

import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService auth;

    @PostMapping("/register")
    public ApiDtos.Token register(@Valid @RequestBody ApiDtos.Register input) {
        return auth.register(input);
    }

    @PostMapping("/login")
    public ApiDtos.Token login(@Valid @RequestBody ApiDtos.Login input) {
        return auth.login(input);
    }
}
