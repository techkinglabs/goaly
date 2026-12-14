package org.techkinglabs.controller;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.techkinglabs.entity.Goal;
import org.techkinglabs.service.GoalService;
import org.techkinglabs.service.TagService;
import org.techkinglabs.service.TargetHistoryService;

import java.time.Clock;
import java.util.List;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

class GoalControllerValidationTest {

    @Test
    void validationErrorShouldReturn400BadRequestNot500InternalServerError() throws Exception {
        GoalService goalService = mock(GoalService.class);
        TargetHistoryService targetHistoryService = mock(TargetHistoryService.class);
        GoalController controller = new GoalController(goalService, targetHistoryService, mock(TagService.class), Clock.systemUTC());

        MockMvc mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler())
                .setMessageConverters(new org.springframework.http.converter.json.JacksonJsonHttpMessageConverter())
                .build();

        MvcResult result = mockMvc.perform(post("/api/goals")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andReturn();

        assertThat(result.getResponse().getStatus()).isEqualTo(400);
    }

    @Test
    void validRequestShouldReturn201Created() throws Exception {
        GoalService goalService = mock(GoalService.class);
        TargetHistoryService targetHistoryService = mock(TargetHistoryService.class);
        GoalController controller = new GoalController(goalService, targetHistoryService, mock(TagService.class), Clock.systemUTC());

        Goal createdGoal = new Goal();
        createdGoal.setId(1L);
        createdGoal.setName("Sleep at 23:00");
        createdGoal.setUnit("hours");
        when(goalService.createGoal(any(Goal.class), any(), any(), any())).thenReturn(createdGoal);
        when(targetHistoryService.getTargetHistory(1L)).thenReturn(List.of());

        MockMvc mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler())
                .setMessageConverters(new org.springframework.http.converter.json.JacksonJsonHttpMessageConverter())
                .build();

        String validJson = """
                {
                    "name": "Sleep at 23:00",
                    "unit": "hours",
                    "active": false,
                    "initialTargetValue": 7,
                    "initialPeriod": "DAY"
                }
                """;

        MvcResult result = mockMvc.perform(post("/api/goals")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validJson))
                .andReturn();

        assertThat(result.getResponse().getStatus()).isEqualTo(201);
    }

    @Test
    void halfSpecifiedInitialTargetShouldReturn400() throws Exception {
        GoalController controller = new GoalController(mock(GoalService.class), mock(TargetHistoryService.class), mock(TagService.class), Clock.systemUTC());
        MockMvc mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler())
                .setMessageConverters(new org.springframework.http.converter.json.JacksonJsonHttpMessageConverter())
                .build();

        // Value without period, and period without value: both invalid.
        for (String json : new String[]{
                "{\"name\":\"Run\",\"unit\":\"km\",\"initialTargetValue\":5}",
                "{\"name\":\"Run\",\"unit\":\"km\",\"initialPeriod\":\"WEEK\"}",
                "{\"name\":\"Run\",\"unit\":\"km\",\"initialTargetValue\":-5,\"initialPeriod\":\"WEEK\"}",
                "{\"name\":\"Run\",\"unit\":\"km\"}"}) {
            MvcResult result = mockMvc.perform(post("/api/goals")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json))
                    .andReturn();
            assertThat(result.getResponse().getStatus()).isEqualTo(400);
        }
    }

    @Test
    void invalidEnumAndOverlongNameShouldReturn400() throws Exception {
        GoalController controller = new GoalController(mock(GoalService.class), mock(TargetHistoryService.class), mock(TagService.class), Clock.systemUTC());
        MockMvc mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler())
                .setMessageConverters(new org.springframework.http.converter.json.JacksonJsonHttpMessageConverter())
                .build();

        String invalidEnum = "{\"name\":\"Run\",\"unit\":\"km\",\"initialTargetValue\":5,\"initialPeriod\":\"FORTNIGHT\"}";
        String overlongName = "{\"name\":\"" + "x".repeat(256) + "\",\"unit\":\"km\",\"initialTargetValue\":5,\"initialPeriod\":\"WEEK\"}";
        String malformed = "{not json";

        for (String json : new String[]{invalidEnum, overlongName, malformed}) {
            MvcResult result = mockMvc.perform(post("/api/goals")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json))
                    .andReturn();
            assertThat(result.getResponse().getStatus()).as(json).isEqualTo(400);
        }
    }

    @Test
    void invalidPriorityShouldReturn400OnCreateAndUpdate() throws Exception {
        GoalController controller = new GoalController(mock(GoalService.class), mock(TargetHistoryService.class), mock(TagService.class), Clock.systemUTC());
        MockMvc mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler())
                .setMessageConverters(new org.springframework.http.converter.json.JacksonJsonHttpMessageConverter())
                .build();

        String create = "{\"name\":\"Run\",\"unit\":\"km\",\"initialTargetValue\":5,\"initialPeriod\":\"WEEK\",\"priority\":\"URGENT\"}";
        assertThat(mockMvc.perform(post("/api/goals")
                        .contentType(MediaType.APPLICATION_JSON).content(create))
                .andReturn().getResponse().getStatus()).isEqualTo(400);

        String update = "{\"name\":\"Run\",\"unit\":\"km\",\"priority\":\"URGENT\"}";
        assertThat(mockMvc.perform(put("/api/goals/1")
                        .contentType(MediaType.APPLICATION_JSON).content(update))
                .andReturn().getResponse().getStatus()).isEqualTo(400);
    }

    @Test
    void explicitPriorityReachesServiceAndAbsentDefaultsToMedium() throws Exception {
        GoalService goalService = mock(GoalService.class);
        TargetHistoryService targetHistoryService = mock(TargetHistoryService.class);
        GoalController controller = new GoalController(goalService, targetHistoryService, mock(TagService.class), Clock.systemUTC());
        Goal createdGoal = new Goal();
        createdGoal.setId(1L);
        createdGoal.setName("Run");
        createdGoal.setUnit("km");
        when(goalService.createGoal(any(Goal.class), any(), any(), any())).thenReturn(createdGoal);
        when(targetHistoryService.getTargetHistory(1L)).thenReturn(List.of());
        MockMvc mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler())
                .setMessageConverters(new org.springframework.http.converter.json.JacksonJsonHttpMessageConverter())
                .build();

        org.mockito.ArgumentCaptor<Goal> captor =
                org.mockito.ArgumentCaptor.forClass(Goal.class);

        MvcResult high = mockMvc.perform(post("/api/goals")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Run\",\"unit\":\"km\",\"initialTargetValue\":5,\"initialPeriod\":\"WEEK\",\"priority\":\"HIGH\"}"))
                .andReturn();
        assertThat(high.getResponse().getStatus()).isEqualTo(201);
        org.mockito.Mockito.verify(goalService).createGoal(captor.capture(), any(), any(), any());
        assertThat(captor.getValue().getPriority())
                .isEqualTo(org.techkinglabs.model.GoalPriority.HIGH);

        org.mockito.Mockito.clearInvocations(goalService);
        MvcResult absent = mockMvc.perform(post("/api/goals")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Run\",\"unit\":\"km\",\"initialTargetValue\":5,\"initialPeriod\":\"WEEK\"}"))
                .andReturn();
        assertThat(absent.getResponse().getStatus()).isEqualTo(201);
        org.mockito.Mockito.verify(goalService).createGoal(captor.capture(), any(), any(), any());
        assertThat(captor.getValue().getPriority())
                .isEqualTo(org.techkinglabs.model.GoalPriority.MEDIUM);
        // The response always carries a priority, never null.
        assertThat(absent.getResponse().getContentAsString())
                .contains("\"priority\":\"MEDIUM\"");
    }

    @Test
    void targetValuesWithMoreThanTwoDecimalPlacesShouldReturn400() throws Exception {
        GoalService goalService = mock(GoalService.class);
        TargetHistoryService targetHistoryService = mock(TargetHistoryService.class);
        GoalController controller = new GoalController(goalService, targetHistoryService, mock(TagService.class), Clock.systemUTC());
        Goal createdGoal = new Goal();
        createdGoal.setId(1L);
        createdGoal.setName("Run");
        createdGoal.setUnit("km");
        when(goalService.createGoal(any(Goal.class), any(), any(), any())).thenReturn(createdGoal);
        when(targetHistoryService.getTargetHistory(1L)).thenReturn(List.of());
        org.techkinglabs.entity.TargetHistory history = new org.techkinglabs.entity.TargetHistory();
        history.setId(9L);
        history.setGoalId(1L);
        history.setValidFrom(java.time.LocalDate.of(2026, 1, 5));
        history.setTargetValue(new java.math.BigDecimal("1.23"));
        history.setPeriod(org.techkinglabs.model.Period.WEEK);
        when(targetHistoryService.addTargetHistory(any(), any(), any(), any(), any(), any()))
                .thenReturn(history);
        MockMvc mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler())
                .setMessageConverters(new org.springframework.http.converter.json.JacksonJsonHttpMessageConverter())
                .build();

        // 0.001 / 1.234 have 3 decimal places: rejected on both the
        // initial target and a later target-history value.
        for (String json : new String[]{
                "{\"name\":\"Run\",\"unit\":\"km\",\"initialTargetValue\":0.001,\"initialPeriod\":\"WEEK\"}",
                "{\"name\":\"Run\",\"unit\":\"km\",\"initialTargetValue\":1.234,\"initialPeriod\":\"WEEK\"}"}) {
            assertThat(mockMvc.perform(post("/api/goals")
                            .contentType(MediaType.APPLICATION_JSON).content(json))
                    .andReturn().getResponse().getStatus()).as(json).isEqualTo(400);
        }
        assertThat(mockMvc.perform(post("/api/goals/1/target")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"validFrom\":\"2026-01-05\",\"targetValue\":0.001,\"period\":\"WEEK\"}"))
                .andReturn().getResponse().getStatus()).isEqualTo(400);

        // Trailing zeros do not count: 1.230 is a 2-decimal value.
        assertThat(mockMvc.perform(post("/api/goals")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Run\",\"unit\":\"km\",\"initialTargetValue\":1.230,\"initialPeriod\":\"WEEK\"}"))
                .andReturn().getResponse().getStatus()).isEqualTo(201);
        assertThat(mockMvc.perform(post("/api/goals/1/target")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"validFrom\":\"2026-01-05\",\"targetValue\":1.230,\"period\":\"WEEK\"}"))
                .andReturn().getResponse().getStatus()).isEqualTo(201);
        // And a plain 2-decimal / integer value passes.
        assertThat(mockMvc.perform(post("/api/goals")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Run\",\"unit\":\"km\",\"initialTargetValue\":1.23,\"initialPeriod\":\"WEEKEND\"}"))
                .andReturn().getResponse().getStatus()).isEqualTo(201);
    }
}
