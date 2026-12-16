package com.farmdirect.order;

import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.boot.test.mock.mockito.SpyBean;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.amqp.rabbit.core.RabbitTemplate;

import com.farmdirect.common.exception.BusinessException;
import com.farmdirect.common.exception.ServiceUnavailableException;
import com.farmdirect.order.client.ConsumerClient;
import com.farmdirect.order.client.ConsumerDto;
import com.farmdirect.order.client.FarmerClient;
import com.farmdirect.order.client.ProductClient;
import com.farmdirect.order.client.ProductDto;
import com.farmdirect.order.repository.OrderRepository;
import com.farmdirect.order.repository.OutboxEventRepository;
import com.farmdirect.order.model.OutboxEvent;
import com.farmdirect.common.messaging.OrderPlacedEvent;

/**
 * Runs the real order-service (controller, service, JPA on H2) with the three
 * downstream clients mocked.
 */
@SpringBootTest(properties = {
                "spring.datasource.url=jdbc:h2:mem:orders;DB_CLOSE_DELAY=-1",
                "spring.datasource.username=sa",
                "spring.datasource.password=",
                "spring.jpa.hibernate.ddl-auto=create-drop",
                "INTERNAL_SERVICE_KEY=test-internal-service-key-0123456789",
                "eureka.client.enabled=false",
                "spring.cloud.discovery.enabled=false"
})
@AutoConfigureMockMvc
class OrderFlowIntegrationTest {

        @Autowired
        MockMvc mvc;
        @Autowired
        OrderRepository orders;
        @SpyBean
        OutboxEventRepository outboxEvents;
        @MockBean
        ConsumerClient consumers;
        @MockBean
        ProductClient products;
        @MockBean
        FarmerClient farmers;
        @MockBean
        RabbitTemplate rabbitTemplate;

        @BeforeEach
        void setUp() {
                orders.deleteAll();
                outboxEvents.deleteAll();
                when(consumers.getConsumer(1L, "CONSUMER", 1L))
                                .thenReturn(new ConsumerDto(1L, "Asha", "12 MG Road", "Hubballi"));
                when(products.reserve(eq("tomato"), eq(10.0), anyString()))
                                .thenReturn(new ProductDto("tomato", 7L, "Tomato", new BigDecimal("40.00"), 90,
                                                "AVAILABLE"));
                when(products.reserve(eq("onion"), eq(5.0), anyString()))
                                .thenReturn(new ProductDto("onion", 8L, "Onion", new BigDecimal("30.50"), 20,
                                                "AVAILABLE"));
        }

        private static String order(String items) {
                return "{\"consumerId\":1,\"paymentMode\":\"UPI\",\"items\":" + items + "}";
        }

        private static final String TWO_ITEMS = "[{\"productId\":\"tomato\",\"quantity\":10},{\"productId\":\"onion\",\"quantity\":5}]";

        private static MockHttpServletRequestBuilder asConsumer(MockHttpServletRequestBuilder request) {
                return request.header("X-FarmDirect-Internal-Key", "test-internal-service-key-0123456789")
                                .header("Idempotency-Key", "integration-order-key")
                                .header("X-FarmDirect-Role", "CONSUMER").header("X-FarmDirect-Profile-Id", "1");
        }

        private static MockHttpServletRequestBuilder asFarmer(MockHttpServletRequestBuilder request) {
                return request.header("X-FarmDirect-Internal-Key", "test-internal-service-key-0123456789")
                                .header("X-FarmDirect-Role", "FARMER").header("X-FarmDirect-Profile-Id", "7");
        }

        private static MockHttpServletRequestBuilder asAdmin(MockHttpServletRequestBuilder request) {
                return request.header("X-FarmDirect-Internal-Key", "test-internal-service-key-0123456789")
                                .header("X-FarmDirect-Role", "ADMIN");
        }

        private String placeOrder() throws Exception {
                String body = mvc
                                .perform(asConsumer(post("/orders").contentType(MediaType.APPLICATION_JSON)
                                                .content(order(TWO_ITEMS))))
                                .andReturn().getResponse().getContentAsString();
                return com.jayway.jsonpath.JsonPath.read(body, "$.id").toString();
        }

        @Test
        void placesOrderAndCalculatesTotal() throws Exception {
                mvc.perform(asConsumer(
                                post("/orders").contentType(MediaType.APPLICATION_JSON).content(order(TWO_ITEMS))))
                                .andExpect(status().isCreated())
                                .andExpect(jsonPath("$.status").value("PLACED"))
                                .andExpect(jsonPath("$.totalAmount").value(552.5)) // 10*40 + 5*30.50
                                .andExpect(jsonPath("$.deliveryAddress").value("12 MG Road, Hubballi"))
                                .andExpect(jsonPath("$.items.length()").value(2));
                org.assertj.core.api.Assertions.assertThat(outboxEvents.findAll())
                                .anySatisfy(event -> {
                                        org.assertj.core.api.Assertions.assertThat(event.getRoutingKey())
                                                        .isEqualTo("order.placed");
                                        org.assertj.core.api.Assertions.assertThat(event.getPayload())
                                                        .contains("\"consumerId\":1");
                                });
                org.assertj.core.api.Assertions.assertThat(orders.count()).isEqualTo(1);
                org.assertj.core.api.Assertions.assertThat(outboxEvents.count()).isEqualTo(1);
        }

        @Test
        void adminCanListAllOrdersButConsumerCannot() throws Exception {
                placeOrder();

                mvc.perform(asAdmin(get("/orders/admin")))
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$[0].consumerId").value(1))
                                .andExpect(jsonPath("$[0].status").value("PLACED"));

                mvc.perform(asConsumer(get("/orders/admin")))
                                .andExpect(status().isForbidden());
        }

        @Test
        void repeatedOrderRequestWithSameKeyReturnsTheOriginalOrder() throws Exception {
                String first = mvc.perform(asConsumer(
                                post("/orders").contentType(MediaType.APPLICATION_JSON).content(order(TWO_ITEMS))))
                                .andExpect(status().isCreated())
                                .andReturn().getResponse().getContentAsString();
                String second = mvc.perform(asConsumer(
                                post("/orders").contentType(MediaType.APPLICATION_JSON).content(order(TWO_ITEMS))))
                                .andExpect(status().isCreated())
                                .andReturn().getResponse().getContentAsString();

                org.assertj.core.api.Assertions.assertThat(com.jayway.jsonpath.JsonPath.read(first, "$.id").toString())
                                .isEqualTo(com.jayway.jsonpath.JsonPath.read(second, "$.id").toString());
                verify(products).reserve(eq("tomato"), eq(10.0), anyString());
                verify(products).reserve(eq("onion"), eq(5.0), anyString());
        }

        @Test
        void rejectsReuseOfOrderKeyWithDifferentRequest() throws Exception {
                mvc.perform(asConsumer(
                                post("/orders").contentType(MediaType.APPLICATION_JSON).content(order(TWO_ITEMS))))
                                .andExpect(status().isCreated());

                mvc.perform(asConsumer(post("/orders").contentType(MediaType.APPLICATION_JSON)
                                .content(order("[{\"productId\":\"tomato\",\"quantity\":2}]"))))
                                .andExpect(status().isConflict());
        }

        @Test
        void outboxInsertFailureRollsBackOrder() throws Exception {
                doThrow(new IllegalStateException("outbox unavailable")).when(outboxEvents).save(any(OutboxEvent.class));

                mvc.perform(asConsumer(
                                post("/orders").contentType(MediaType.APPLICATION_JSON).content(order(TWO_ITEMS))))
                                .andExpect(status().isInternalServerError());

                org.assertj.core.api.Assertions.assertThat(orders.count()).isZero();
                org.assertj.core.api.Assertions.assertThat(outboxEvents.count()).isZero();
                verify(products).release(eq("tomato"), eq(10.0), anyString());
                verify(products).release(eq("onion"), eq(5.0), anyString());
        }

        @Test
        void releasesAlreadyReservedStockWhenALaterItemFails() throws Exception {
                when(products.reserve(eq("onion"), eq(5.0), anyString()))
                                .thenThrow(new BusinessException("Insufficient stock for 'Onion'"));

                mvc.perform(asConsumer(
                                post("/orders").contentType(MediaType.APPLICATION_JSON).content(order(TWO_ITEMS))))
                                .andExpect(status().isConflict())
                                .andExpect(jsonPath("$.message").value("Insufficient stock for 'Onion'"));

                verify(products).release(eq("tomato"), eq(10.0), anyString()); // compensation
                verify(products, never()).release(eq("onion"), anyDouble(), anyString());
                org.assertj.core.api.Assertions.assertThat(orders.count()).isZero();
        }

        @Test
        void returns503WhenProductServiceIsDown() throws Exception {
                when(products.reserve(eq("tomato"), eq(10.0), anyString()))
                                .thenThrow(new ServiceUnavailableException("product-service is down"));

                mvc.perform(asConsumer(post("/orders").contentType(MediaType.APPLICATION_JSON)
                                .content(order("[{\"productId\":\"tomato\",\"quantity\":10}]"))))
                                .andExpect(status().isServiceUnavailable());
        }

        @Test
        void validatesRequest() throws Exception {
                mvc.perform(asConsumer(post("/orders").contentType(MediaType.APPLICATION_JSON).content(order("[]"))))
                                .andExpect(status().isBadRequest());
                mvc.perform(asConsumer(post("/orders").contentType(MediaType.APPLICATION_JSON)
                                .content(order("[{\"productId\":\"tomato\",\"quantity\":-2}]"))))
                                .andExpect(status().isBadRequest());
        }

        @Test
        void rejectsOrderWithoutConsumerIdentity() throws Exception {
                mvc.perform(post("/orders").header("X-FarmDirect-Internal-Key", "test-internal-service-key-0123456789")
                                .contentType(MediaType.APPLICATION_JSON).content(order(TWO_ITEMS)))
                                .andExpect(status().isForbidden());
        }

        @Test
        void walksThroughStatusesAndRejectsSkipping() throws Exception {
                String id = placeOrder();

                mvc.perform(asFarmer(put("/orders/" + id + "/status").param("value", "SHIPPED")))
                                .andExpect(status().isConflict());
                mvc.perform(asFarmer(put("/orders/" + id + "/status").param("value", "CONFIRMED")))
                                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CONFIRMED"));
                mvc.perform(asFarmer(put("/orders/" + id + "/status").param("value", "SHIPPED")))
                                .andExpect(status().isOk());
                mvc.perform(asFarmer(put("/orders/" + id + "/status").param("value", "DELIVERED")))
                                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("DELIVERED"));
                org.assertj.core.api.Assertions.assertThat(outboxEvents.findAll())
                                .extracting(event -> event.getRoutingKey()).contains("order.delivered");
        }

        @Test
        void cancelReleasesStockOnceAndIsIdempotent() throws Exception {
                String id = placeOrder();

                mvc.perform(asConsumer(put("/orders/" + id + "/cancel")))
                                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CANCELLED"));
                mvc.perform(asConsumer(put("/orders/" + id + "/cancel"))).andExpect(status().isOk());

                verify(products).release(eq("tomato"), eq(10.0), anyString());
                verify(products).release(eq("onion"), eq(5.0), anyString());
                org.assertj.core.api.Assertions.assertThat(outboxEvents.findAll())
                                .extracting(event -> event.getRoutingKey())
                                .contains("order.placed", "order.cancelled");
        }

        @Test
        void shippedOrderCannotBeCancelled() throws Exception {
                String id = placeOrder();
                mvc.perform(asFarmer(put("/orders/" + id + "/status").param("value", "CONFIRMED")));
                mvc.perform(asFarmer(put("/orders/" + id + "/status").param("value", "SHIPPED")));

                mvc.perform(asConsumer(put("/orders/" + id + "/cancel"))).andExpect(status().isConflict());
                verify(products, never()).release(eq("tomato"), anyDouble(), anyString());
        }

        @Test
        void ratesEachFarmerOnceAfterDelivery() throws Exception {
                String id = placeOrder();

                mvc.perform(asConsumer(put("/orders/" + id + "/rate").param("value", "5")))
                                .andExpect(status().isConflict()); // not delivered
                for (String s : new String[] { "CONFIRMED", "SHIPPED", "DELIVERED" }) {
                        mvc.perform(asFarmer(put("/orders/" + id + "/status").param("value", s)));
                }
                mvc.perform(asConsumer(put("/orders/" + id + "/rate").param("value", "4")))
                                .andExpect(status().isOk()).andExpect(jsonPath("$.rated").value(true));
                mvc.perform(asConsumer(put("/orders/" + id + "/rate").param("value", "4")))
                                .andExpect(status().isConflict());

                verify(farmers).rate(7L, 4);
                verify(farmers).rate(8L, 4);
                org.assertj.core.api.Assertions.assertThat(outboxEvents.findAll())
                                .extracting(event -> event.getRoutingKey()).contains("farmer.rated");
                org.assertj.core.api.Assertions.assertThat(outboxEvents.findAll())
                                .filteredOn(event -> event.getRoutingKey().equals("farmer.rated"))
                                .hasSize(2);
        }

        @Test
        void listsOrdersForConsumerAndFarmer() throws Exception {
                placeOrder();

                mvc.perform(asConsumer(get("/orders").param("consumerId", "1")))
                                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1));
                mvc.perform(asFarmer(get("/orders/farmer/7")))
                                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1));
                mvc.perform(asFarmer(get("/orders/farmer/999")))
                                .andExpect(status().isForbidden());
                mvc.perform(asConsumer(get("/orders/12345"))).andExpect(status().isNotFound());
        }
}
