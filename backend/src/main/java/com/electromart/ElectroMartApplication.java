package com.electromart;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.security.autoconfigure.UserDetailsServiceAutoConfiguration;

@SpringBootApplication(exclude = UserDetailsServiceAutoConfiguration.class)
public class ElectroMartApplication {

    public static void main(String[] args) {
        var arguments = java.util.Arrays.asList(args);
        if (arguments.contains("--electromart.maintenance=init-key")) {
            try {
                String directory = System.getenv("ELECTROMART_KEY_DIRECTORY");
                if (directory == null || directory.isBlank()) throw new IllegalArgumentException("Use the local launcher to select a protected key directory.");
                com.electromart.maintenance.SigningKeyTool.generate(java.nio.file.Path.of(directory));
            } catch (Exception exception) {
                System.err.println("Signing-key setup failed: " + exception.getMessage());
                System.exit(1);
            }
            return;
        }
        var application = new SpringApplication(ElectroMartApplication.class);
        if (arguments.contains("--electromart.maintenance=bootstrap-admin")
                || arguments.contains("--electromart.maintenance=migrate")) {
            application.setWebApplicationType(WebApplicationType.NONE);
            try (var context = application.run(args)) { /* The maintenance runner finishes before closing. */ }
        } else application.run(args);
    }
}
