package com.nirbhay.payment;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.http.MediaType;
import com.fasterxml.jackson.databind.ObjectMapper;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class PaymentControllerTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper mapper;
    @Test void roundTrip() throws Exception {
        var result=mvc.perform(post("/api/payments").header("Idempotency-Key","integration-test").contentType(MediaType.APPLICATION_JSON)
            .content("{\"reference\":\"ORD-API\",\"amount\":25000,\"currency\":\"INR\",\"provider\":\"RAZORPAY\"}"))
            .andExpect(status().isCreated()).andExpect(jsonPath("$.status").value("PENDING")).andReturn();
        String id=mapper.readTree(result.getResponse().getContentAsString()).get("id").asText();
        mvc.perform(post("/api/payments/"+id+"/simulate").contentType(MediaType.APPLICATION_JSON).content("{\"outcome\":\"success\"}"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("SUCCEEDED"));
        mvc.perform(post("/api/payments/"+id+"/refunds").header("Idempotency-Key","refund-test").contentType(MediaType.APPLICATION_JSON).content("{\"amount\":10000}"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("PARTIALLY_REFUNDED"));
        mvc.perform(post("/api/webhooks/mock").header("X-Demo-Timestamp",String.valueOf(java.time.Instant.now().getEpochSecond())).header("X-Demo-Signature","00")
            .contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isUnauthorized());
    }
}
