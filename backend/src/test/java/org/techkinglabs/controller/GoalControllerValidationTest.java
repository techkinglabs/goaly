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
}
