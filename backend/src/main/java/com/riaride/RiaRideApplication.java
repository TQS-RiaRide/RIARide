package com.riaride;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/** Entry point of the RiaRide backend. */
@SpringBootApplication
public class RiaRideApplication {

  /** Starts the Spring Boot application with the given command-line arguments. */
  public static void main(String[] args) {
    SpringApplication.run(RiaRideApplication.class, args);
  }
}
