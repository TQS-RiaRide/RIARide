package com.riaride.acceptance;

import static io.restassured.RestAssured.given;

import io.cucumber.java.en.When;
import io.restassured.http.ContentType;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;

// Step definitions for RIA-119 (backend locale contract at guest sign-up).
public class LocaleSteps {

  @Autowired private ScenarioContext scenario;

  @Autowired private GuestSignUpSteps guestSignUp;

  @When(
      "a guest signs up with email {string}, password {string}, that stay code and locale"
          + " {string}")
  public void aGuestSignsUpWithLocale(String email, String password, String locale) {
    scenario.setLastResponse(
        given()
            .contentType(ContentType.JSON)
            .body(
                Map.of(
                    "email",
                    email,
                    "password",
                    password,
                    "stayCode",
                    guestSignUp.stayCode(),
                    "locale",
                    locale))
            .when()
            .post("/api/v1/guests"));
  }
}
