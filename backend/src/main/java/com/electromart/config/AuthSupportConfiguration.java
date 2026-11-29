package com.electromart.config;

import java.time.Clock;
import javax.sql.DataSource;
import com.electromart.auth.AuthRateLimiter;
import com.electromart.auth.PasswordService;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.support.JdbcTransactionManager;
import org.springframework.transaction.PlatformTransactionManager;

@Configuration(proxyBeanMethods = false)
public class AuthSupportConfiguration {
    @Bean Clock authClock() { return Clock.systemUTC(); }
    @Bean PasswordService passwordService() { return new PasswordService(); }
    @Bean AuthRateLimiter authRateLimiter(Clock clock) { return new AuthRateLimiter(clock); }
    @Bean PlatformTransactionManager transactionManager(DataSource dataSource) {
        return new JdbcTransactionManager(dataSource);
    }
}
