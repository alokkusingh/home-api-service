package com.alok.home.integration;

import com.alok.home.HomeApiServiceApplication;
import com.alok.home.commons.audit.client.AuditEventClient;
import com.alok.home.commons.audit.model.AuditEventRequest;
import com.alok.home.commons.audit.model.AuditOutcome;
import com.alok.home.commons.constant.Account;
import com.alok.home.commons.dto.api.response.InvestmentsResponse;
import com.alok.home.commons.dto.api.response.InvestmentsRorMetricsResponse;
import com.alok.home.commons.dto.api.response.TransactionResponse;
import com.alok.home.commons.dto.api.response.TransactionsResponse;
import com.alok.home.commons.entity.FamilyProfile;
import com.alok.home.commons.repository.FamilyProfileRepository;
import com.alok.home.commons.repository.MedicalLabResultRepository;
import com.alok.home.commons.repository.MedicalMemberLabRepository;
import com.alok.home.response.proto.GetInvestmentsResponseOuterClass;
import com.alok.home.response.proto.GetInvestmentsRorMetricsResponseOuterClass;
import com.alok.home.response.proto.GetRawInvestmentsResponseOuterClass;
import com.alok.home.service.BankService;
import com.alok.home.service.CacheService;
import com.alok.home.service.ExpenseService;
import com.alok.home.service.InvestmentService;
import com.alok.home.service.OdionService;
import com.alok.home.service.SummaryService;
import com.alok.home.service.TaxService;
import com.alok.home.service.TimelineService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.times;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(
        classes = HomeApiServiceApplication.class,
        properties = "server.servlet.context-path=/home/api"
)
@AutoConfigureMockMvc
@ActiveProfiles("test")
class HomeApiEndpointsIntegrationTest {

    private static final MediaType PROTOBUF = MediaType.parseMediaType("application/x-protobuf");

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private AuditEventClient auditEventClient;

    @MockBean
    private BankService bankService;

    @MockBean
    private CacheService cacheService;

    @MockBean
    private ExpenseService expenseService;

    @MockBean
    private FamilyProfileRepository familyProfileRepository;

    @MockBean
    private InvestmentService investmentService;

    @MockBean
    private MedicalMemberLabRepository medicalMemberLabRepository;

    @MockBean
    private MedicalLabResultRepository medicalLabResultRepository;

    @MockBean
    private OdionService odionService;

    @MockBean
    private SummaryService summaryService;

    @MockBean
    private TaxService taxService;

    @MockBean
    private TimelineService timelineService;

    @Test
    void bankAndCacheRoutesInvokeTheirHandlers() throws Exception {
        mockMvc.perform(apiGet("/bank/transactions"))
                .andExpect(status().isOk());
        mockMvc.perform(apiGet("/bank/transactions").param("statementFileName", "statement.csv"))
                .andExpect(status().isOk());
        mockMvc.perform(apiGet("/bank/transactions/42"))
                .andExpect(status().isOk());
        mockMvc.perform(apiGet("/bank/salary/bycompany"))
                .andExpect(status().isOk());
        mockMvc.perform(apiGet("/cache/evict-all"))
                .andExpect(status().isAccepted());

        verify(bankService).getAllTransactions();
        verify(bankService).getAllTransactions("statement.csv");
        verify(bankService).getTransaction(42);
        verify(bankService).getSalaryByCompany();
        verify(cacheService).evictAllCaches();
    }

    @Test
    void expenseRoutesBindOptionalAndRequiredParameters() throws Exception {
        mockMvc.perform(apiGet("/expense"))
                .andExpect(status().isOk());
        mockMvc.perform(apiGet("/expense").param("category", "Groceries"))
                .andExpect(status().isOk());
        mockMvc.perform(apiGet("/expense").param("yearMonth", "2024-06").param("category", "Groceries"))
                .andExpect(status().isOk());
        mockMvc.perform(apiGet("/expense").param("yearMonth", "current_month"))
                .andExpect(status().isOk());
        mockMvc.perform(apiGet("/expense").param("year", "2024").param("category", "Groceries"))
                .andExpect(status().isOk());
        mockMvc.perform(apiGet("/expense/categories/names"))
                .andExpect(status().isOk());
        mockMvc.perform(apiGet("/expense/months"))
                .andExpect(status().isOk());
        mockMvc.perform(apiGet("/expense/monthly/categories/Groceries"))
                .andExpect(status().isOk());
        mockMvc.perform(apiGet("/expense/sum_by_category_month").param("yearMonth", "2024-06"))
                .andExpect(status().isOk());
        mockMvc.perform(apiGet("/expense/sum_by_category_year").param("year", "2024"))
                .andExpect(status().isOk());
        mockMvc.perform(apiGet("/expense/sum_by_month").param("year", "2024"))
                .andExpect(status().isOk());
        mockMvc.perform(apiGet("/expense/sum_by_year").param("year", "2024"))
                .andExpect(status().isOk());
        mockMvc.perform(apiGet("/expense/current_month_by_day"))
                .andExpect(status().isOk());

        mockMvc.perform(apiGet("/expense").param("year", "not-a-year"))
                .andExpect(status().isBadRequest());
        when(expenseService.getMonthWiseExpenseCategorySum("invalid"))
                .thenThrow(new IllegalArgumentException("Invalid yearMonth"));
        mockMvc.perform(apiGet("/expense/sum_by_category_month").param("yearMonth", "invalid"))
                .andExpect(status().isBadRequest());

        verify(expenseService).getAllExpenses();
        verify(expenseService).getExpensesForCategory("Groceries");
        verify(expenseService).getExpensesForMonth(YearMonth.of(2024, 6), "Groceries");
        verify(expenseService).getExpensesForYear(2024, "Groceries");
        verify(expenseService).getExpenseCategories();
        verify(expenseService).getExpenseMonths();
        verify(expenseService).getMonthlyExpenseForCategory("Groceries");
        verify(expenseService).getMonthWiseExpenseCategorySum("2024-06");
        verify(expenseService).getYearWiseExpenseCategorySum(2024);
        verify(expenseService).getMonthWiseExpenseSum(2024);
        verify(expenseService).getYearWiseExpenseSum(2024);
        verify(expenseService).getCurrentMonthExpensesSumByDay(LocalDate.now());
    }

    @Test
    void familyRoutesReturnMappedMemberAndNotFound() throws Exception {
        FamilyProfile member = org.mockito.Mockito.mock(FamilyProfile.class);
        when(member.getId()).thenReturn(17L);
        when(member.getName()).thenReturn("TestMember");
        when(member.getEmail()).thenReturn("member@example.test");
        when(member.getMobile()).thenReturn("5550100");
        when(familyProfileRepository.findAll()).thenReturn(List.of(member));
        when(familyProfileRepository.findByName("TestMember")).thenReturn(Optional.of(member));
        when(familyProfileRepository.findByName("Missing")).thenReturn(Optional.empty());

        mockMvc.perform(apiGet("/family/members"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].name").value("TestMember"))
                .andExpect(jsonPath("$[0].email").value("member@example.test"));
        mockMvc.perform(apiGet("/family/members/TestMember"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("TestMember"));
        mockMvc.perform(apiGet("/family/members/Missing"))
                .andExpect(status().isNotFound());

        verify(familyProfileRepository).findAll();
        verify(familyProfileRepository).findByName("TestMember");
        verify(familyProfileRepository).findByName("Missing");
    }

    @Test
    void investmentRoutesCoverJsonAndProtobufRepresentations() throws Exception {
        when(investmentService.getAllInvestments()).thenReturn(InvestmentsResponse.builder()
                .investmentAmount(1L)
                .asOnValue(2L)
                .investmentsByType(Map.of())
                .investmentsValueByType(Map.of())
                .monthInvestments(List.of())
                .build());
        when(investmentService.getInvestmentsReturnMetrics()).thenReturn(
                InvestmentsRorMetricsResponse.builder().investmentsRorMetrics(List.of()).build());
        when(investmentService.getMonthInvestments(YearMonth.of(2024, 6))).thenReturn(List.of());
        when(investmentService.getYearInvestments(2024)).thenReturn(List.of());
        when(investmentService.getHeadInvestments("Equity")).thenReturn(List.of());

        mockMvc.perform(apiGet("/investment/all"))
                .andExpect(status().isOk());
        MvcResult allProto = mockMvc.perform(apiGet("/investment/all").accept(PROTOBUF))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(PROTOBUF))
                .andReturn();
        assertThat(GetInvestmentsResponseOuterClass.GetInvestmentsResponse
                .parseFrom(allProto.getResponse().getContentAsByteArray())).isNotNull();

        mockMvc.perform(apiGet("/investment/return"))
                .andExpect(status().isOk());
        MvcResult returnProto = mockMvc.perform(apiGet("/investment/return").accept(PROTOBUF))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(PROTOBUF))
                .andReturn();
        assertThat(GetInvestmentsRorMetricsResponseOuterClass.GetInvestmentsRorMetricsResponse
                .parseFrom(returnProto.getResponse().getContentAsByteArray())).isNotNull();

        mockMvc.perform(apiGet("/investment/month/2024-06"))
                .andExpect(status().isOk());
        MvcResult monthProto = mockMvc.perform(apiGet("/investment/month/2024-06").accept(PROTOBUF))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(PROTOBUF))
                .andReturn();
        assertThat(GetRawInvestmentsResponseOuterClass.GetRawInvestmentsResponse
                .parseFrom(monthProto.getResponse().getContentAsByteArray())).isNotNull();

        mockMvc.perform(apiGet("/investment/year/2024"))
                .andExpect(status().isOk());
        mockMvc.perform(apiGet("/investment/head/Equity"))
                .andExpect(status().isOk());
        MvcResult headProto = mockMvc.perform(apiGet("/investment/head/Equity").accept(PROTOBUF))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(PROTOBUF))
                .andReturn();
        assertThat(GetRawInvestmentsResponseOuterClass.GetRawInvestmentsResponse
                .parseFrom(headProto.getResponse().getContentAsByteArray())).isNotNull();

        verify(investmentService, org.mockito.Mockito.times(2)).getAllInvestments();
        verify(investmentService, org.mockito.Mockito.times(2)).getInvestmentsReturnMetrics();
        verify(investmentService, org.mockito.Mockito.times(2)).getMonthInvestments(YearMonth.of(2024, 6));
        verify(investmentService).getYearInvestments(2024);
        verify(investmentService, org.mockito.Mockito.times(2)).getHeadInvestments("Equity");
    }

    @Test
    void medicalRoutesQueryTheirRepositories() throws Exception {
        when(medicalMemberLabRepository.findByEntityIdOrderByTestDateDesc(9L)).thenReturn(List.of());
        when(medicalLabResultRepository.findHistoricalTrends(9L, 3)).thenReturn(List.of());

        mockMvc.perform(apiGet("/medical/timeline/9"))
                .andExpect(status().isOk())
                .andExpect(content().json("[]"));
        mockMvc.perform(apiGet("/medical/trends").param("entityId", "9").param("metricId", "3"))
                .andExpect(status().isOk())
                .andExpect(content().json("[]"));

        verify(medicalMemberLabRepository).findByEntityIdOrderByTestDateDesc(9L);
        verify(medicalLabResultRepository).findHistoricalTrends(9L, 3);
    }

    @Test
    void odionRoutesBindAccountEnum() throws Exception {
        Account account = Account.values()[0];

        mockMvc.perform(apiGet("/odion/transactions"))
                .andExpect(status().isOk());
        mockMvc.perform(apiGet("/odion/transactions/" + account.name()))
                .andExpect(status().isOk());
        mockMvc.perform(apiGet("/odion/accounts"))
                .andExpect(status().isOk());
        mockMvc.perform(apiGet("/odion/monthly/transaction"))
                .andExpect(status().isOk());
        mockMvc.perform(apiGet("/odion/transactions/NOT_AN_ACCOUNT"))
                .andExpect(status().isBadRequest());

        verify(odionService).getAllTransactions();
        verify(odionService).getAllTransactions(account);
        verify(odionService).getAllAccountBalance();
        verify(odionService).getMonthlyAccountTransaction();
    }

    @Test
    void summaryTaxAndTimelineRoutesInvokeTheirServices() throws Exception {
        mockMvc.perform(apiGet("/summary/monthly"))
                .andExpect(status().isOk());
        mockMvc.perform(apiGet("/summary/monthly").param("lastXMonths", "3").param("sinceMonth", "2024-01"))
                .andExpect(status().isOk());
        mockMvc.perform(apiGet("/tax/all"))
                .andExpect(status().isOk());
        mockMvc.perform(apiGet("/timeline/family"))
                .andExpect(status().isOk());
        mockMvc.perform(apiGet("/timeline/events"))
                .andExpect(status().isOk());
        mockMvc.perform(apiGet("/timeline/events/123"))
                .andExpect(status().isOk());

        verify(summaryService).getMonthSummary(null, YearMonth.of(2007, 6));
        verify(summaryService).getMonthSummary(3, YearMonth.of(2024, 1));
        verify(taxService).getAllTaxes();
        verify(timelineService).getGlobalProfilesTimeline();
        verify(timelineService).getGlobalEventsTimeline();
        verify(timelineService).getLifeEventDetails(123L);
    }

    @Test
    void malformedNumericDateAndMissingQueryArgumentsReturnBadRequest() throws Exception {
        mockMvc.perform(apiGet("/bank/transactions/not-an-id"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(apiGet("/investment/year/not-a-year"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(apiGet("/investment/month/2024-13"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(apiGet("/summary/monthly").param("lastXMonths", "not-an-integer"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(apiGet("/summary/monthly").param("sinceMonth", "2024-13"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(apiGet("/medical/trends"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(apiGet("/medical/trends").param("entityId", "not-a-long").param("metricId", "3"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(apiGet("/medical/trends").param("entityId", "9").param("metricId", "not-an-integer"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(apiGet("/expense").param("yearMonth", "2024-13"))
                .andExpect(status().isBadRequest());

        org.mockito.Mockito.verifyNoInteractions(
                bankService,
                investmentService,
                summaryService,
                medicalMemberLabRepository,
                medicalLabResultRepository,
                expenseService
        );
    }

    @Test
    void malformedTimelineIdsReturnBadRequestWithoutCallingTheService() throws Exception {
        mockMvc.perform(apiGet("/timeline/events/not-a-long"))
                .andExpect(status().isBadRequest());

        org.mockito.Mockito.verifyNoInteractions(timelineService);
    }

    @Test
    void protectedUserEndpointsRejectMissingHomeAuthTokens() throws Exception {
        mockMvc.perform(get("/home/api/expense")
                        .contextPath("/home/api")
                        .header(HttpHeaders.HOST, "api.example.test")
                        .header("issuer", "home-stack-auth"))
                .andExpect(status().isUnauthorized());

        org.mockito.Mockito.verifyNoInteractions(expenseService);
    }

    @Test
    void everySupportedOdionAccountValueBindsToTheService() throws Exception {
        for (Account account : Account.values()) {
            mockMvc.perform(apiGet("/odion/transactions/" + account.name()))
                    .andExpect(status().isOk());
            verify(odionService).getAllTransactions(account);
        }
    }

    @Test
    void representationNegotiationAndCacheHeadersArePartOfTheHttpContract() throws Exception {
        when(bankService.getAllTransactions()).thenReturn(TransactionsResponse.builder()
                .transactions(List.of(TransactionsResponse.Transaction.builder()
                        .id(42)
                        .description("fixture transaction")
                        .build()))
                .count(1)
                .build());
        when(bankService.getTransaction(42)).thenReturn(TransactionResponse.builder().id(42).build());

        mockMvc.perform(apiGet("/bank/transactions"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.count").value(1))
                .andExpect(jsonPath("$.transactions[0].id").value(42))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header()
                        .exists(HttpHeaders.CACHE_CONTROL));
        mockMvc.perform(apiGet("/bank/transactions/42"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(42))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header()
                        .string(HttpHeaders.CACHE_CONTROL, "no-cache"));
        mockMvc.perform(apiGet("/investment/all").accept(MediaType.TEXT_PLAIN))
                .andExpect(status().isNotAcceptable());
        mockMvc.perform(apiGet("/bank/transactions").accept(MediaType.TEXT_PLAIN))
                .andExpect(status().isNotAcceptable());
    }

    @Test
    void apiAuditCapturesRouteOutcomeAndStatusWithoutQueryValues() throws Exception {
        mockMvc.perform(apiGet("/expense").param("category", "Sensitive Category"))
                .andExpect(status().isOk());
        mockMvc.perform(apiGet("/expense").param("year", "not-a-year"))
                .andExpect(status().isBadRequest());

        ArgumentCaptor<AuditEventRequest> events = ArgumentCaptor.forClass(AuditEventRequest.class);
        verify(auditEventClient, times(2)).record(events.capture());

        AuditEventRequest successfulEvent = events.getAllValues().get(0);
        assertThat(successfulEvent.actor()).isEqualTo("localhost");
        assertThat(successfulEvent.action()).isEqualTo("GET /expense");
        assertThat(successfulEvent.requestPath()).isEqualTo("/expense");
        assertThat(successfulEvent.requestPath()).doesNotContain("Sensitive Category");
        assertThat(successfulEvent.outcome()).isEqualTo(AuditOutcome.SUCCESS);
        assertThat(successfulEvent.statusCode()).isEqualTo(200);

        AuditEventRequest failedEvent = events.getAllValues().get(1);
        assertThat(failedEvent.action()).isEqualTo("GET /expense");
        assertThat(failedEvent.outcome()).isEqualTo(AuditOutcome.FAILURE);
        assertThat(failedEvent.statusCode()).isEqualTo(400);
    }

    @Test
    void securedRoutesRejectRequestsWithoutAnAuthenticatedLocalCaller() throws Exception {
        mockMvc.perform(get("/home/api/bank/transactions")
                        .contextPath("/home/api")
                        .header(HttpHeaders.HOST, "api.example.test"))
                .andExpect(status().isForbidden());
    }

    @Test
    void endpointsRejectUnsupportedHttpMethodsAndMalformedPathParameters() throws Exception {
        mockMvc.perform(post("/home/api/bank/transactions")
                        .contextPath("/home/api")
                        .header(HttpHeaders.HOST, "localhost:8080"))
                .andExpect(status().isMethodNotAllowed());
        mockMvc.perform(apiGet("/investment/month/not-a-month"))
                .andExpect(status().isBadRequest());
    }

    private MockHttpServletRequestBuilder apiGet(String path) {
        return get("/home/api" + path)
                .contextPath("/home/api")
                .header(HttpHeaders.HOST, "localhost:8080")
                .accept(MediaType.APPLICATION_JSON);
    }
}