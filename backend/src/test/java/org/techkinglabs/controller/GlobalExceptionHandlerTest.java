package org.techkinglabs.controller;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.mock.http.MockHttpInputMessage;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class GlobalExceptionHandlerTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    @Test
    void unmappedPathReturns404Not500() {
        // /actuator/env is not exposed, so Spring raises
        // NoResourceFoundException; it must not fall through to the
        // generic Exception handler, which would answer 500.
        ResponseEntity<Map<String, Object>> response = handler.handleNoResourceFound(
                new NoResourceFoundException(HttpMethod.GET, "actuator/env", "actuator/env"));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void malformedBodyReturns400Not500() {
        ResponseEntity<Map<String, Object>> response = handler.handleUnreadableRequest(
                new HttpMessageNotReadableException("bad json", new MockHttpInputMessage(new byte[0])));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    }
}
