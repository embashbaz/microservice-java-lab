package com.fooddelivery;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * End-to-end test of the order flow. Runs against in-memory H2 with the seeded demo data.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class OrderFlowIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Value("${app.seed.default-password}")
    private String seedPassword;

    @Test
    void protectedEndpointsRequireAToken() throws Exception {
        mockMvc.perform(get("/api/orders/my")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/restaurants")).andExpect(status().isOk());
    }

    @Test
    void fullOrderFlow() throws Exception {
        String customerToken = login("alice");

        JsonNode restaurants = json(get("/api/restaurants").param("city", "Accra"), null, 200);
        assertThat(restaurants).isNotEmpty();
        long restaurantId = restaurants.get(0).get("id").asLong();

        JsonNode menu = json(get("/api/restaurants/{id}/menu", restaurantId).param("availableOnly", "true"), null, 200);
        long menuItemId = menu.get(0).get("id").asLong();
        double price = menu.get(0).get("price").asDouble();

        String body = """
                {"restaurantId": %d, "items": [{"menuItemId": %d, "quantity": 2}]}
                """.formatted(restaurantId, menuItemId);
        JsonNode order = json(post("/api/orders").contentType(MediaType.APPLICATION_JSON).content(body),
                customerToken, 201);

        assertThat(order.get("status").asText()).isEqualTo("PLACED");
        assertThat(order.get("totalAmount").asDouble()).isEqualTo(price * 2);
        assertThat(order.get("deliveryStatus").asText()).isEqualTo("ASSIGNED");
        long orderId = order.get("id").asLong();
        long deliveryId = order.get("deliveryId").asLong();

        JsonNode delivery = json(get("/api/deliveries/order/{id}", orderId), customerToken, 200);
        String driverToken = login(usernameOf(delivery.get("driverId").asLong()));

        // A customer cannot drive the delivery.
        mockMvc.perform(patch("/api/deliveries/{id}/status", deliveryId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\": \"PICKED_UP\"}"))
                .andExpect(status().isForbidden());

        json(patch("/api/deliveries/{id}/status", deliveryId).contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\": \"PICKED_UP\"}"), driverToken, 200);
        assertThat(json(get("/api/orders/{id}", orderId), customerToken, 200).get("status").asText())
                .isEqualTo("OUT_FOR_DELIVERY");

        json(patch("/api/deliveries/{id}/status", deliveryId).contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\": \"DELIVERED\"}"), driverToken, 200);
        assertThat(json(get("/api/orders/{id}", orderId), customerToken, 200).get("status").asText())
                .isEqualTo("DELIVERED");
    }

    @Test
    void orderingAnItemFromAnotherRestaurantIsRejected() throws Exception {
        String token = login("alice");
        JsonNode restaurants = json(get("/api/restaurants"), null, 200);
        long first = restaurants.get(0).get("id").asLong();
        long second = restaurants.get(1).get("id").asLong();
        long foreignItem = json(get("/api/restaurants/{id}/menu", second), null, 200).get(0).get("id").asLong();

        String body = """
                {"restaurantId": %d, "items": [{"menuItemId": %d, "quantity": 1}]}
                """.formatted(first, foreignItem);
        mockMvc.perform(post("/api/orders")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").exists());
    }

    private String login(String username) throws Exception {
        String body = objectMapper.writeValueAsString(Map.of("username", username, "password", seedPassword));
        return json(post("/api/customers/login").contentType(MediaType.APPLICATION_JSON).content(body), null, 200)
                .get("token").asText();
    }

    private String usernameOf(long customerId) throws Exception {
        String adminToken = login("admin");
        return json(get("/api/customers/{id}", customerId), adminToken, 200).get("username").asText();
    }

    private JsonNode json(MockHttpServletRequestBuilder request, String token, int expectedStatus) throws Exception {
        if (token != null) {
            request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
        }
        String content = mockMvc.perform(request)
                .andExpect(status().is(expectedStatus))
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(content);
    }
}
