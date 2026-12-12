package com.riaride;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.json.JsonMapper;

// Integration test (Failsafe): the API contract the frontend is built against (RIA-1107). The
// OpenAPI document is committed in contracts/openapi/, and the frontend generates its API types
// from that file. This test fails when the API no longer matches the committed document, so a
// backend change that would break the UI is seen here, in the same pull request.
//
// After a deliberate API change, rewrite the file and regenerate the frontend types:
//   ./mvnw verify -DskipUnitTests=true -Dit.test=OpenApiContractIT -Dopenapi.update=true
//   (then, in frontend/) npm run api:types
@IntegrationTest
class OpenApiContractIT {

  private static final Path CONTRACT = Path.of("..", "contracts", "openapi", "riaride-api.json");

  private static final JsonMapper JSON =
      JsonMapper.builder().enable(SerializationFeature.INDENT_OUTPUT).build();

  @Autowired private MockMvc mvc;

  @Test
  void shouldMatchTheCommittedContract() throws Exception {
    var served =
        JSON.readTree(
            mvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString());
    if (Boolean.getBoolean("openapi.update")) {
      Files.createDirectories(CONTRACT.getParent());
      Files.writeString(CONTRACT, JSON.writeValueAsString(served) + "\n");
    }

    assertThat(Files.exists(CONTRACT))
        .as("The API contract %s is missing: run this test with -Dopenapi.update=true", CONTRACT)
        .isTrue();
    JsonNode committed = JSON.readTree(Files.readString(CONTRACT));

    assertThat(served)
        .as(
            "The API no longer matches %s. If the change is deliberate, run this test with"
                + " -Dopenapi.update=true, then npm run api:types in frontend/",
            CONTRACT)
        .isEqualTo(committed);
  }
}
