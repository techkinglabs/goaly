package org.techkinglabs.config;

import org.junit.jupiter.api.Test;
import org.springframework.web.servlet.config.annotation.CorsRegistration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class WebConfigTest {

    @Test
    void noOriginsConfiguredRegistersNoCorsMapping() {
        CorsRegistry registry = mock(CorsRegistry.class);

        new WebConfig(new String[0]).addCorsMappings(registry);
        new WebConfig(new String[]{""}).addCorsMappings(registry);
        new WebConfig(new String[]{"  "}).addCorsMappings(registry);

        verify(registry, never()).addMapping(any());
    }

    @Test
    void configuredOriginsRegisterMappingWithCredentials() {
        CorsRegistry registry = mock(CorsRegistry.class);
        CorsRegistration registration = mock(CorsRegistration.class);
        when(registry.addMapping("/api/**")).thenReturn(registration);
        when(registration.allowedOrigins(any(String[].class))).thenReturn(registration);
        when(registration.allowedMethods(any(String[].class))).thenReturn(registration);
        when(registration.allowCredentials(anyBoolean())).thenReturn(registration);
        when(registration.maxAge(anyLong())).thenReturn(registration);

        new WebConfig(new String[]{"http://localhost:5173"})
                .addCorsMappings(registry);

        verify(registry).addMapping("/api/**");
        verify(registration).allowedOrigins("http://localhost:5173");
        verify(registration).allowCredentials(true);
    }
}
