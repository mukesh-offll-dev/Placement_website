package com.gces.placementcell.config;

import com.gces.placementcell.security.AdminAuthFilter;
import com.gces.placementcell.security.CustomAccessDeniedHandler;
import com.gces.placementcell.security.CustomAuthenticationEntryPoint;
import com.gces.placementcell.security.CustomUserDetailsService;
import com.gces.placementcell.security.PasswordChangeRequiredFilter;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.AuthenticationProvider;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import jakarta.servlet.DispatcherType;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

/**
 * Security configuration for Placement Cell.
 * Secures /admin/** endpoints requiring ADMIN or PLACEMENT_OFFICER authority.
 */
@Configuration
@EnableWebSecurity
// Without this, every @PreAuthorize in the controllers is inert: the annotations
// read as protection but enforce nothing, leaving only the URL rules below.
@EnableMethodSecurity
@RequiredArgsConstructor
public class SecurityConfig {

    private final CorsConfig corsConfig;
    private final AdminAuthFilter adminAuthFilter;
    private final PasswordChangeRequiredFilter passwordChangeRequiredFilter;
    private final CustomAuthenticationEntryPoint authenticationEntryPoint;
    private final CustomAccessDeniedHandler accessDeniedHandler;
    private final CustomUserDetailsService customUserDetailsService;

    /**
     * HTTP Basic bypasses LoginAttemptLimiter (it authenticates through the provider directly),
     * so it is off unless explicitly enabled, e.g. for tests or tooling.
     */
    @Value("${app.security.http-basic-enabled:false}")
    private boolean httpBasicEnabled;

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        if (httpBasicEnabled) {
            http.httpBasic(Customizer.withDefaults());
        } else {
            http.httpBasic(AbstractHttpConfigurer::disable);
        }
        http
            .cors(cors -> cors.configurationSource(corsConfig.corsConfigurationSource()))
            .csrf(AbstractHttpConfigurer::disable)
            .sessionManagement(session ->
                session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .exceptionHandling(exceptions -> exceptions
                .authenticationEntryPoint(authenticationEntryPoint)
                .accessDeniedHandler(accessDeniedHandler)
            )
            .authorizeHttpRequests(auth -> auth
                // Boot filters the ERROR dispatch too. Without this, now that the
                // default is authenticated(), a 404 or 500 on a public path would be
                // forwarded to /error and answered 401 — and the frontend treats 401
                // as an expired session and signs the user out.
                .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                // A server-sent-event stream completes on an async dispatch that carries no new credentials.
                .dispatcherTypeMatchers(DispatcherType.ASYNC).permitAll()
                // Public dev & infrastructure endpoints
                .requestMatchers("/h2-console/**").permitAll()
                .requestMatchers("/actuator/**").permitAll()
                .requestMatchers("/health").permitAll()
                // Must precede the /auth/** permitAll: only an existing admin may create another.
                .requestMatchers("/auth/register/admin").hasRole("ADMIN")
                // Students cannot register themselves; the placement cell creates their accounts.
                .requestMatchers("/auth/register/student", "/auth/register").denyAll()
                // Any signed-in role may change its own password (must precede the /auth/** permitAll).
                .requestMatchers("/auth/change-password").authenticated()
                .requestMatchers("/auth/**").permitAll()
                // No controller may also be mapped under "/api/...": the context path is
                // already /api, so such a duplicate arrives as /api/api/... and slips past
                // every rule here (that is how /api/api/auth/register/admin was open to
                // students). Deny the doubled prefix outright as a backstop.
                .requestMatchers("/api/**").denyAll()
                // Admin endpoints require ADMIN or PLACEMENT_OFFICER authority
                .requestMatchers("/admin/**").hasAnyRole("ADMIN", "PLACEMENT_OFFICER")
                // Student endpoints – restricted to STUDENT role
                .requestMatchers("/student/**").hasRole("STUDENT")
                // Faculty advisors: their own department only (scoped again in the services).
                .requestMatchers("/faculty/**").hasRole("FACULTY_ADVISOR")
                // Project media is only ever called from the student pages.
                .requestMatchers("/projects/**").hasRole("STUDENT")
                // Job listings are read-only here (posting and editing live under
                // /admin/jobs), so students can browse drives before signing in.
                .requestMatchers(HttpMethod.GET, "/jobs", "/jobs/**").permitAll()
                // Everything below serves or mutates a specific person's data: resumes
                // (/students/{id}/resume), stored files and notifications. These were
                // reachable without a login, so anyone could download or delete another
                // student's resume. Authenticated rather than STUDENT-only, because the
                // admin student detail page reads resumes too.
                // Note: this proves a caller is signed in, not senseless ownership;
                // per-owner checks still belong in the services.
                .requestMatchers("/students/**").authenticated()
                // Project images stay behind sign-in like every other file: the frontend
                // fetches them with the token (ProtectedMedia), so no public rule is needed.
                // Company logos only; resumes, project files and verification documents stay private.
                .requestMatchers(HttpMethod.GET, "/files/view/logos/**", "/files/download/logos/**").permitAll()
                .requestMatchers("/files/**").authenticated()
                .requestMatchers("/notifications/**").authenticated()
                // Deny by default: a new controller is protected until a rule opens it.
                .anyRequest().authenticated()
            )
            .addFilterBefore(adminAuthFilter, UsernamePasswordAuthenticationFilter.class)
            .addFilterAfter(passwordChangeRequiredFilter, AdminAuthFilter.class)
            // Allow H2 console frames in dev
            .headers(headers -> headers.frameOptions(frame -> frame.sameOrigin()));

        return http.build();
    }

    // AdminAuthFilter and PasswordChangeRequiredFilter are @Component filters, which Boot would
    // otherwise also register on the servlet container, running them outside the security chain.
    @Bean
    public FilterRegistrationBean<AdminAuthFilter> adminAuthFilterRegistration(AdminAuthFilter filter) {
        FilterRegistrationBean<AdminAuthFilter> registration = new FilterRegistrationBean<>(filter);
        registration.setEnabled(false);
        return registration;
    }

    @Bean
    public FilterRegistrationBean<PasswordChangeRequiredFilter> passwordChangeRequiredFilterRegistration(
            PasswordChangeRequiredFilter filter) {
        FilterRegistrationBean<PasswordChangeRequiredFilter> registration = new FilterRegistrationBean<>(filter);
        registration.setEnabled(false);
        return registration;
    }

    @Bean
    public AuthenticationProvider authenticationProvider() {
        DaoAuthenticationProvider provider = new DaoAuthenticationProvider();
        provider.setUserDetailsService(customUserDetailsService);
        provider.setPasswordEncoder(passwordEncoder());
        return provider;
    }

    @Bean
    public AuthenticationManager authenticationManager(AuthenticationConfiguration config) throws Exception {
        return config.getAuthenticationManager();
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }
}
