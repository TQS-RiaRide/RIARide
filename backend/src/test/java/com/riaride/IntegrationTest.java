package com.riaride;

import com.riaride.accounts.TechnicianDirectory;
import com.riaride.telemetry.VehicleCommands;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

// The application context most integration tests share (RIA-1110). Spring caches a context per
// distinct configuration, and each one starts its own PostgreSQL container, so a test class that
// declares its own mocks or imports pays for a new one. This one has PostgreSQL in
// Testcontainers, MockMvc, the fixed clock, and mocks of the ports that reach outside the
// application: the JwtDecoder (tests stub the token of each role), the vehicle commands (MQTT is
// off) and the Keycloak technician directory. Spring resets the mocks after each test. A test
// that needs other mocks, its own properties or a real port declares its own configuration.
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@SpringBootTest
@AutoConfigureMockMvc
@Import({TestcontainersConfiguration.class, FixedClockConfiguration.class})
@MockitoBean(types = {JwtDecoder.class, VehicleCommands.class, TechnicianDirectory.class})
public @interface IntegrationTest {}
