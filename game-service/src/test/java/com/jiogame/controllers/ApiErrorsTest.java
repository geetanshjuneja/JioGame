package com.jiogame.controllers;

import static org.assertj.core.api.Assertions.assertThat;

import com.jiogame.dto.ApiError;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

class ApiErrorsTest {
    @Test
    void preservesTheErrorStatusAndReasonAndDisablesCaching() {
        var response = new ApiErrors().responseStatus(new ResponseStatusException(
                HttpStatus.CONFLICT, "This question already has an answer."));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(response.getHeaders().getFirst(HttpHeaders.CACHE_CONTROL)).isEqualTo("no-store");
        assertThat(response.getBody()).isEqualTo(new ApiError("This question already has an answer."));
    }
}
