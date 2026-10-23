package com.uob.mapandcatch;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

import com.uob.mapandcatch.config.DatabaseBootstrapInitializer;

@SpringBootApplication
public class MapAndCatchApplication {

	public static void main(String[] args) {
		SpringApplication application = new SpringApplication(MapAndCatchApplication.class);
		application.addInitializers(new DatabaseBootstrapInitializer());
		application.run(args);
	}

}
