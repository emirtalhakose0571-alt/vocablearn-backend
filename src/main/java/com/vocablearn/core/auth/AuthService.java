package com.vocablearn.core.auth;


public interface AuthService {

	AuthResultDto register(RegisterRequestDto request);

	AuthResultDto login(LoginRequestDto request);
}
