package com.electromart.maintenance;

import java.time.Clock;
import com.electromart.auth.AuthFailure;
import com.electromart.auth.PasswordService;
import org.flywaydb.core.Flyway;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnNotWebApplication;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnNotWebApplication
@ConditionalOnProperty(name="electromart.maintenance", havingValue="bootstrap-admin")
public final class MaintenanceRunner implements ApplicationRunner {
    private final BootstrapService bootstrap;
    public MaintenanceRunner(Flyway flyway, PasswordService passwords, Clock clock) {
        bootstrap = new BootstrapService(flyway, passwords, clock);
    }
    @Override public void run(ApplicationArguments arguments) {
        var result = bootstrap.provision(required("ELECTROMART_ADMIN_USERNAME"), required("ELECTROMART_ADMIN_PASSWORD"),
                required("ELECTROMART_ADMIN_DISPLAY_NAME"), required("ELECTROMART_SHOP_CODE"),
                required("ELECTROMART_SHOP_NAME"), required("ELECTROMART_SHOP_ADDRESS"));
        System.out.println("First Admin provisioned successfully (user ID " + result.userId() + ").");
    }
    private static String required(String name) {
        String value = System.getenv(name);
        if (value == null || value.isEmpty())
            throw new AuthFailure(400,"MAINTENANCE_INPUT_REQUIRED","Use the local bootstrap-admin launcher to supply all required inputs.");
        return value;
    }
}
