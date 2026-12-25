package com.jiogame.dto;

import java.util.List;

/** Carries one submitted answer. The question format determines which answer field is used. */
public record AnswerSubmission(String questionId, Integer selectedOption, List<Integer> selectedOptions, String value) {}
