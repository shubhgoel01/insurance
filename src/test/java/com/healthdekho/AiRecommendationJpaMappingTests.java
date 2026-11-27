package com.healthdekho;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import com.healthdekho.entity.AiRecommendationItem;
import com.healthdekho.entity.AiRecommendationRequest;
import com.healthdekho.entity.Customer;
import com.healthdekho.entity.InsuranceProduct;
import com.healthdekho.repository.AiRecommendationItemRepository;
import com.healthdekho.repository.AiRecommendationRequestRepository;

import jakarta.persistence.EntityManager;

@SpringBootTest
@Transactional
class AiRecommendationJpaMappingTests {

    private static final Instant REQUESTED_AT = Instant.parse("2026-11-27T05:15:00.123456Z");

    @Autowired
    private AiRecommendationRequestRepository requestRepository;

    @Autowired
    private AiRecommendationItemRepository itemRepository;

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void requestRoundTripsAllColumnsAndLoadsItsCustomerLazily() {
        Customer customer = saveCustomer();
        AiRecommendationRequest request = newRequest(customer);
        String goals = "Protect future household expenses. ".repeat(40);
        request.setInsuranceGoals(goals);
        request.setPreferredTerm(24);
        request.setPreferredType("HEALTH");
        UUID requestId = requestRepository.saveAndFlush(request).getRecommendationRequestId();

        assertThat(requestId).isNotNull();
        assertThat(jdbc.queryForMap("select * from ai_recommendation_request where recommendation_request_id = ?",
                requestId))
                .containsEntry("recommendation_request_id", requestId)
                .containsEntry("customer_id", customer.getCustomerId())
                .containsEntry("insurance_goals", goals)
                .containsEntry("preferred_term", 24)
                .containsEntry("preferred_type", "HEALTH")
                .containsEntry("calculated_age", 26)
                .containsEntry("model_name", request.getModelName())
                .containsEntry("model_version", request.getModelVersion())
                .containsEntry("prompt_version", request.getPromptVersion())
                .containsEntry("requested_at", Timestamp.from(REQUESTED_AT));

        entityManager.clear();
        AiRecommendationRequest reloaded = requestRepository.findById(requestId).orElseThrow();
        var persistence = entityManager.getEntityManagerFactory().getPersistenceUnitUtil();
        assertThat(persistence.isLoaded(reloaded, "customer")).isFalse();
        assertThat(reloaded).usingRecursiveComparison().ignoringFields("customer").isEqualTo(request);
        assertThat(reloaded.getCustomer().getCustomerId()).isEqualTo(customer.getCustomerId());
    }

    @Test
    void requestPreferencesCanBeNull() {
        UUID requestId = saveRequest().getRecommendationRequestId();
        entityManager.clear();
        var reloaded = requestRepository.findById(requestId).orElseThrow();

        assertThat(reloaded.getInsuranceGoals()).isNull();
        assertThat(reloaded.getPreferredTerm()).isNull();
        assertThat(reloaded.getPreferredType()).isNull();
    }

    @Test
    void itemRoundTripsAllColumnsAndLoadsBothAssociationsLazily() {
        var request = requestRepository.save(newRequest(saveCustomer()));
        var product = saveProduct();
        var item = newItem(request, product);
        item.setSelectedForRegistration(true);
        UUID itemId = itemRepository.saveAndFlush(item).getRecommendationItemId();

        assertThat(itemId).isNotNull();
        assertThat(jdbc.queryForMap("select * from ai_recommendation_item where recommendation_item_id = ?", itemId))
                .containsEntry("recommendation_item_id", itemId)
                .containsEntry("recommendation_request_id", request.getRecommendationRequestId())
                .containsEntry("product_id", product.getProductId())
                .containsEntry("rank_order", 1)
                .containsEntry("recommendation_reason", item.getRecommendationReason())
                .containsEntry("suitability", item.getSuitability())
                .containsEntry("selected_for_registration", true);

        entityManager.clear();
        var reloaded = itemRepository.findById(itemId).orElseThrow();
        var persistence = entityManager.getEntityManagerFactory().getPersistenceUnitUtil();
        assertThat(persistence.isLoaded(reloaded, "recommendationRequest")).isFalse();
        assertThat(persistence.isLoaded(reloaded, "product")).isFalse();
        assertThat(reloaded).usingRecursiveComparison().ignoringFields("recommendationRequest", "product")
                .isEqualTo(item);
        assertThat(reloaded.getRecommendationRequest().getRecommendationRequestId())
                .isEqualTo(request.getRecommendationRequestId());
        assertThat(reloaded.getProduct().getProductId()).isEqualTo(product.getProductId());
    }

    @Test
    void rejectsDuplicateProductWithinOneRequest() {
        var request = saveRequest();
        var product = saveProduct();
        itemRepository.saveAndFlush(newItem(request, product));

        assertDatabaseRejection(() -> itemRepository.saveAndFlush(newItem(request, product)), "23505");
    }

    @Test
    void allowsTheSameProductInDifferentRequests() {
        var customer = saveCustomer();
        var product = saveProduct();
        var first = requestRepository.save(newRequest(customer));
        var second = requestRepository.save(newRequest(customer));
        var firstItem = itemRepository.save(newItem(first, product));
        var secondItem = itemRepository.saveAndFlush(newItem(second, product));

        assertThat(firstItem.getRecommendationItemId()).isNotEqualTo(secondItem.getRecommendationItemId());
        entityManager.clear();
        assertThat(itemRepository.findById(secondItem.getRecommendationItemId()).orElseThrow()
                .getSelectedForRegistration()).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"recommendation_request_id", "customer_id", "calculated_age", "model_name",
            "model_version", "prompt_version", "requested_at"})
    void postgresRejectsNullInRequiredRequestColumns(String column) {
        UUID requestId = saveRequest().getRecommendationRequestId();
        assertDatabaseRejection(() -> jdbc.update("update ai_recommendation_request set " + column
                + " = null where recommendation_request_id = ?", requestId), "23502");
    }

    @ParameterizedTest
    @ValueSource(strings = {"recommendation_item_id", "recommendation_request_id", "product_id", "rank_order",
            "recommendation_reason", "suitability", "selected_for_registration"})
    void postgresRejectsNullInRequiredItemColumns(String column) {
        UUID itemId = saveItem().getRecommendationItemId();
        assertDatabaseRejection(() -> jdbc.update("update ai_recommendation_item set " + column
                + " = null where recommendation_item_id = ?", itemId), "23502");
    }

    @Test
    void postgresRejectsAnUnknownCustomerReference() {
        UUID requestId = saveRequest().getRecommendationRequestId();
        assertDatabaseRejection(() -> jdbc.update(
                "update ai_recommendation_request set customer_id = ? where recommendation_request_id = ?",
                UUID.randomUUID(), requestId), "23503");
    }

    @ParameterizedTest
    @ValueSource(strings = {"recommendation_request_id", "product_id"})
    void postgresRejectsUnknownItemReferences(String column) {
        UUID itemId = saveItem().getRecommendationItemId();
        assertDatabaseRejection(() -> jdbc.update("update ai_recommendation_item set " + column
                + " = ? where recommendation_item_id = ?", UUID.randomUUID(), itemId), "23503");
    }

    private static void assertDatabaseRejection(Runnable write, String sqlState) {
        assertThatThrownBy(write::run).isInstanceOf(DataIntegrityViolationException.class)
                .rootCause().isInstanceOfSatisfying(SQLException.class,
                        exception -> assertThat(exception.getSQLState()).isEqualTo(sqlState));
    }

    private AiRecommendationRequest saveRequest() {
        return requestRepository.saveAndFlush(newRequest(saveCustomer()));
    }

    private AiRecommendationItem saveItem() {
        return itemRepository.saveAndFlush(newItem(saveRequest(), saveProduct()));
    }

    private Customer saveCustomer() {
        var customer = new Customer();
        customer.setFullName("Recommendation Mapping Test Customer");
        customer.setEmail(UUID.randomUUID() + "@example.com");
        customer.setPasswordHash("unused-in-test");
        customer.setDateOfBirth(LocalDate.of(2000, 1, 1));
        customer.setCustomerStatus("ACTIVE");
        customer.setCreatedAt(REQUESTED_AT);
        customer.setUpdatedAt(REQUESTED_AT);
        entityManager.persist(customer);
        return customer;
    }

    private InsuranceProduct saveProduct() {
        var product = new InsuranceProduct();
        product.setProductCode(UUID.randomUUID().toString());
        product.setPolicyName("Recommendation Mapping Test Product");
        product.setPolicyType("HEALTH");
        product.setTermMonths(12);
        product.setPremiumFrequency("MONTHLY");
        product.setPremiumAmount(new BigDecimal("100.00"));
        product.setSumInsured(new BigDecimal("10000.00"));
        product.setMinEntryAge(18);
        product.setMaxEntryAge(70);
        product.setActive(true);
        entityManager.persist(product);
        return product;
    }

    private static AiRecommendationRequest newRequest(Customer customer) {
        var request = new AiRecommendationRequest();
        request.setCustomer(customer);
        request.setCalculatedAge(26);
        request.setModelName("fixture-model");
        request.setModelVersion("fixture-model-version");
        request.setPromptVersion("fixture-prompt-version");
        request.setRequestedAt(REQUESTED_AT);
        return request;
    }

    private static AiRecommendationItem newItem(AiRecommendationRequest request, InsuranceProduct product) {
        var item = new AiRecommendationItem();
        item.setRecommendationRequest(request);
        item.setProduct(product);
        item.setRankOrder(1);
        item.setRecommendationReason("Fixture recommendation reason");
        item.setSuitability("Fixture suitability");
        item.setSelectedForRegistration(false);
        return item;
    }
}
