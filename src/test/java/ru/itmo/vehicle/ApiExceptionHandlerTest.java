package ru.itmo.vehicle;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import ru.itmo.vehicle.exception.ApiExceptionHandler;
import ru.itmo.vehicle.exception.UnauthorizedException;

import static org.junit.jupiter.api.Assertions.*;

class ApiExceptionHandlerTest {
    private final ApiExceptionHandler handler = new ApiExceptionHandler();

    @Test
    void unauthorizedForEventStreamHasNoBody() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Accept", "text/event-stream");

        ResponseEntity<ApiExceptionHandler.ApiError> response =
                handler.handleUnauthorized(new UnauthorizedException("Требуется авторизация"), request);

        assertEquals(HttpStatus.UNAUTHORIZED, response.getStatusCode());
        assertNull(response.getBody());
    }

    @Test
    void unauthorizedForJsonKeepsErrorBody() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Accept", "application/json");

        ResponseEntity<ApiExceptionHandler.ApiError> response =
                handler.handleUnauthorized(new UnauthorizedException("Требуется авторизация"), request);

        assertEquals(HttpStatus.UNAUTHORIZED, response.getStatusCode());
        assertNotNull(response.getBody());
        assertEquals("Требуется авторизация", response.getBody().errors().get("general"));
    }
}
