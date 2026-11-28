package com.healthdekho.security;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import com.fasterxml.jackson.databind.ObjectMapper;

@SpringBootTest
@AutoConfigureMockMvc
class FrontendCorsTests {

    private static final String FRONTEND_ORIGIN = "http://localhost:5173";
    private static final String OTHER_ORIGIN = "http://localhost:5174";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper objectMapper;

    @ParameterizedTest
    @CsvSource({
            "POST, /api/auth/register",
            "POST, /api/auth/login",
            "GET, /api/customers/me",
            "GET, /api/policies",
            "GET, /api/products/available",
            "GET, /api/payments/history",
            "POST, /api/policies",
            "GET, /api/recommendations",
            "GET, /api/recommendations/00000000-0000-0000-0000-000000000001",
            "POST, /api/recommendations",
            "GET, /api/policies/by-number/HDP-2026-0001",
            "GET, /api/policies/by-number/HDP-2026-0001/installments",
            "GET, /api/policies/by-number/HDP-2026-0001/payments",
            "POST, /api/policies/by-number/HDP-2026-0001/payments"
    })
    void acceptsPreflightForEveryFrontendRoute(String method, String path) throws Exception {
        mvc.perform(preflight(path, FRONTEND_ORIGIN, method))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, FRONTEND_ORIGIN))
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_METHODS, method))
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_HEADERS, "authorization, content-type"))
                .andExpect(header().doesNotExist(HttpHeaders.WWW_AUTHENTICATE));
    }

    @Test
    void rejectsAnUnapprovedOriginOnPreflightAndActualRequests() throws Exception {
        mvc.perform(preflight("/api/customers/me", OTHER_ORIGIN, "GET"))
                .andExpect(status().isForbidden())
                .andExpect(header().doesNotExist(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN));
        mvc.perform(post("/api/auth/login").header(HttpHeaders.ORIGIN, OTHER_ORIGIN)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden())
                .andExpect(header().doesNotExist(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN));
    }

    @Test
    void preflightDoesNotAllowUnmappedMethodsOrUnapprovedHeaders() throws Exception {
        mvc.perform(preflight("/api/customers/me", FRONTEND_ORIGIN, "POST"))
                .andExpect(status().isForbidden())
                .andExpect(header().doesNotExist(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN));
        mvc.perform(options("/api/customers/me").header(HttpHeaders.ORIGIN, FRONTEND_ORIGIN)
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "GET")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS, "x-unapproved"))
                .andExpect(status().isForbidden())
                .andExpect(header().doesNotExist(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN));
        mvc.perform(options("/api/customers/me"))
                .andExpect(status().isUnauthorized());
    }

    @ParameterizedTest
    @CsvSource({
            "GET, /api/customers/me",
            "GET, /api/payments/history",
            "POST, /api/policies",
            "POST, /api/recommendations",
            "POST, /api/policies/by-number/HDP-2026-0001/payments"
    })
    void protectedOperationsStillRequireAValidToken(String method, String path) throws Exception {
        var operation = request(HttpMethod.valueOf(method), path).header(HttpHeaders.ORIGIN, FRONTEND_ORIGIN);
        if ("POST".equals(method)) {
            operation.contentType(MediaType.APPLICATION_JSON).content("{}");
        }
        mvc.perform(operation)
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, FRONTEND_ORIGIN))
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"));
        mvc.perform(operation.header(HttpHeaders.AUTHORIZATION, "Bearer invalid-token"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, FRONTEND_ORIGIN))
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"));
    }

    @Test
    @Transactional
    void allowsRegistrationLoginAndProfileFromTheApprovedOrigin() throws Exception {
        String email = UUID.randomUUID() + "@example.com";
        mvc.perform(post("/api/auth/register").header(HttpHeaders.ORIGIN, FRONTEND_ORIGIN)
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"email":"%s","password":"CorsTest1!","fullName":"CORS Customer",
                                 "dateOfBirth":"1995-05-15","phone":"9876543210"}
                                """.formatted(email)))
                .andExpect(status().isCreated())
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, FRONTEND_ORIGIN));

        var login = mvc.perform(post("/api/auth/login").header(HttpHeaders.ORIGIN, FRONTEND_ORIGIN)
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"email":"%s","password":"CorsTest1!"}
                                """.formatted(email)))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, FRONTEND_ORIGIN))
                .andReturn();
        String token = objectMapper.readTree(login.getResponse().getContentAsString()).get("accessToken").asText();

        mvc.perform(get("/api/customers/me").header(HttpHeaders.ORIGIN, FRONTEND_ORIGIN)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, FRONTEND_ORIGIN))
                .andExpect(jsonPath("$.email").value(email));
    }

    private MockHttpServletRequestBuilder preflight(String path, String origin, String method) {
        return options(path)
                .header(HttpHeaders.ORIGIN, origin)
                .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, method)
                .header(HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS, "authorization, content-type");
    }
}
