package dev.arthur.pitwall;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class PitwallApplication {

	public static void main(String[] args) {
		SpringApplication.run(PitwallApplication.class, args);
	}

}
