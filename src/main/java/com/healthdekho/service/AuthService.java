package com.healthdekho.service;

import com.healthdekho.dto.request.CustomerRegistrationRequest;
import com.healthdekho.dto.request.LoginRequest;
import com.healthdekho.dto.response.AuthResponse;
import com.healthdekho.dto.response.CustomerRegistrationResponse;

public interface AuthService {

    CustomerRegistrationResponse register(CustomerRegistrationRequest request);

    AuthResponse login(LoginRequest request);
}
