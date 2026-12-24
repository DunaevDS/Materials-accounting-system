package ru.example.materials.web.dto;

public record TokenResponse(String accessToken, String tokenType, long expiresIn) {}
