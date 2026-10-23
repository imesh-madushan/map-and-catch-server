package com.uob.mapandcatch.service;

import com.uob.mapandcatch.enums.GameType;
import com.uob.mapandcatch.enums.QuestionType;

import java.util.List;

public record PreparedQuestion(
        GameType gameType,
        QuestionType questionType,
        String prompt,
        String imageUrl,
        List<String> options,
        String answerJson) {}
