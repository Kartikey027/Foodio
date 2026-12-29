package food.identity;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties={"spring.datasource.url=${TEST_DATABASE_URL:jdbc:h2:mem:test;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE}","spring.datasource.password=${TEST_DATABASE_PASSWORD:test}"})
@AutoConfigureMockMvc
class IdentityTest {
    @Autowired MockMvc api;
    @Autowired ObjectMapper json;

    @Test void customerLifecycle() throws Exception {
        String body = """
            {"name":"Sam","email":"sam@example.com","password":"test-only-123","role":"ADMIN"}
            """;
        String auth = "/api/v1/auth/";
        String me = "/api/v1/users/me";
        api.perform(get(me)).andExpect(status().isUnauthorized());
        api.perform(post(auth+"register").contentType("application/json").content("{}"))
            .andExpect(status().isBadRequest());
        api.perform(post(auth+"register").contentType("application/json").content(body))
            .andExpect(status().isCreated()).andExpect(jsonPath("$.user.role").value("CUSTOMER"));
        api.perform(post(auth+"register").contentType("application/json").content(body))
            .andExpect(status().isConflict());
        api.perform(post(auth+"login").contentType("application/json").content(body.replace("123","456")))
            .andExpect(status().isUnauthorized());
        var result = api.perform(post(auth+"login").contentType("application/json").content(body))
            .andExpect(status().isOk()).andReturn();
        String bearer = "Bearer " + json.readTree(result.getResponse().getContentAsString()).get("token").asText();
        api.perform(get(me).header("Authorization",bearer)).andExpect(jsonPath("$.name").value("Sam"));
        api.perform(get("/api/v1/admin/users").header("Authorization",bearer)).andExpect(status().isForbidden());
        api.perform(post(auth+"logout").header("Authorization",bearer)).andExpect(status().isNoContent());
        api.perform(get(me).header("Authorization",bearer)).andExpect(status().isUnauthorized());
    }

    private String customer(String name) throws Exception {
        String body = """
            {"name":"%s","email":"%s@example.com","password":"test-only-123"}
            """.formatted(name,name);
        var response = api.perform(post("/api/v1/auth/register").contentType("application/json").content(body))
            .andExpect(status().isCreated()).andReturn().getResponse();
        return "Bearer " + json.readTree(response.getContentAsString()).get("token").asText();
    }

    @Test void addressesArePrivate() throws Exception {
        String owner = customer("alice"), other = customer("bob");
        String path = "/api/v1/users/me/addresses";
        String data = """
            {"label":"Home","street":"12 Park Road","city":"Delhi","postalCode":"110001"}
            """;
        api.perform(get(path)).andExpect(status().isUnauthorized());
        api.perform(post(path).header("Authorization",owner).contentType("application/json").content("{}"))
            .andExpect(status().isBadRequest());
        var result = api.perform(post(path).header("Authorization",owner).contentType("application/json").content(data))
            .andExpect(status().isCreated()).andReturn();
        String item = path + "/" + json.readTree(result.getResponse().getContentAsString()).get("id").asText();
        api.perform(get(path).header("Authorization",other)).andExpect(jsonPath("$").isEmpty());
        api.perform(patch(item).header("Authorization",other).contentType("application/json").content(data))
            .andExpect(status().isNotFound());
        api.perform(delete(item).header("Authorization",other)).andExpect(status().isNotFound());
        api.perform(patch(item).header("Authorization",owner).contentType("application/json").content(data.replace("Home","Work")))
            .andExpect(status().isOk());
        api.perform(get(path).header("Authorization",owner)).andExpect(jsonPath("$[0].label").value("Work"));
        api.perform(delete(item).header("Authorization",owner)).andExpect(status().isNoContent());
        api.perform(get(path).header("Authorization",owner)).andExpect(jsonPath("$").isEmpty());
    }
}
