package com.hatch.simulator.security;

import com.hatch.simulator.SimulatorProperties;
import jakarta.servlet.DispatcherType;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
import org.springframework.security.web.SecurityFilterChain;

@Configuration
public class SecurityConfig {

    static final String PAGE_USER = "hatch";

    // The Graph API paths (/v27.0/...) are open, like Meta's: each call checks its own bearer token (GraphController).
    // So are the pretend businesses' systems (/hooks/...), which Hatch's Webhook steps call like any business's.
    // Everything else, the page and its API, needs the page password over HTTP Basic.
    // No CSRF tokens: the page's API only accepts JSON bodies, which another site can't send here without a CORS
    // preflight, and the simulator allows none. Error pages are open, so a failed call shows its real status.
    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http.authorizeHttpRequests((requests) -> requests.dispatcherTypeMatchers(DispatcherType.ERROR).permitAll());
        http.authorizeHttpRequests((requests) -> requests.requestMatchers("/v*/**", "/hooks/**").permitAll().anyRequest().authenticated());
        http.httpBasic((basic) -> basic.realmName("Meta simulator"));
        http.sessionManagement((session) -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS));
        http.csrf((csrf) -> csrf.disable());
        return http.build();
    }

    @Bean
    UserDetailsService pageUser(SimulatorProperties simulator) {
        if (simulator.password().isBlank()) throw new IllegalStateException("SIMULATOR_PASSWORD is not set, so nobody could sign in to the simulator's page");
        PasswordEncoder encoder = PasswordEncoderFactories.createDelegatingPasswordEncoder();
        UserDetails user = User.withUsername(PAGE_USER).password(encoder.encode(simulator.password())).build();
        return new InMemoryUserDetailsManager(user);
    }
}
