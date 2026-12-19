package com.brickroad.starcreator_webservice;

import io.swagger.v3.oas.annotations.OpenAPIDefinition;
import io.swagger.v3.oas.annotations.enums.SecuritySchemeIn;
import io.swagger.v3.oas.annotations.enums.SecuritySchemeType;
import io.swagger.v3.oas.annotations.info.Contact;
import io.swagger.v3.oas.annotations.info.Info;
import io.swagger.v3.oas.annotations.security.SecurityScheme;
import io.swagger.v3.oas.annotations.servers.Server;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
@OpenAPIDefinition(
		info = @Info(title = "Stellar Foundry API", version = "0.1.2",
				description = "Generates scientifically grounded star systems: stars, planets, moons, rings and belts. "
						+ "Free to try without a key, up to a daily request limit per IP address. "
						+ "The X-RateLimit-Remaining response header shows how many requests are left.",
				contact = @Contact(name = "Source on GitHub", url = "https://github.com/capierc3/starcreator-webservice")),
		// Relative, so "Try it out" always calls the host that served the docs
		servers = @Server(url = "/", description = "This server"))
@SecurityScheme(name = "ApiKey", type = SecuritySchemeType.APIKEY, in = SecuritySchemeIn.HEADER,
		paramName = "X-Api-Key", description = "Needed to save systems or run reports. Also lifts the daily limit.")
public class StarCreatorWebserviceApplication {

	public static void main(String[] args) {
		SpringApplication.run(StarCreatorWebserviceApplication.class, args);
	}

}
