package io.pulsegate.common.web;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

class GlobalExceptionHandlerTest {

    enum Colour {
        RED,
        GREEN
    }

    record Paint(@NotBlank String name, Colour colour) {
    }

    @RestController
    static class PaintController {

        @PostMapping("/paints")
        String create(@Valid @RequestBody Paint paint) {
            return paint.name();
        }

        @GetMapping("/paints")
        String list(@RequestParam Colour colour, @RequestParam(defaultValue = "10") int limit) {
            return colour + ":" + limit;
        }

        @GetMapping("/missing")
        String missing() {
            throw ApiException.notFound("Paint", 7);
        }
    }

    private final MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new PaintController())
            .setControllerAdvice(new GlobalExceptionHandler())
            .build();

    @Test
    void invalidEnumInBodyListsTheAcceptedValues() throws Exception {
        mockMvc.perform(post("/paints").contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"x\",\"colour\":\"BLUE\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("colour"))
                .andExpect(jsonPath("$.fieldErrors[0].message").value("must be one of RED, GREEN"));
    }

    @Test
    void unparseableBodyDoesNotEchoParserInternals() throws Exception {
        mockMvc.perform(post("/paints").contentType(MediaType.APPLICATION_JSON).content("{not json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Request body is missing or is not valid JSON"));
    }

    @Test
    void beanValidationFailuresAreReportedPerField() throws Exception {
        mockMvc.perform(post("/paints").contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("name"));
    }

    @Test
    void invalidQueryParametersNameTheParameter() throws Exception {
        mockMvc.perform(get("/paints").param("colour", "BLUE"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("colour"))
                .andExpect(jsonPath("$.fieldErrors[0].message").value("must be one of RED, GREEN"));
        mockMvc.perform(get("/paints").param("colour", "RED").param("limit", "lots"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("limit"))
                .andExpect(jsonPath("$.fieldErrors[0].message").value("must be a number"));
        mockMvc.perform(get("/paints"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("colour"))
                .andExpect(jsonPath("$.fieldErrors[0].message").value("is required"));
    }

    @Test
    void apiExceptionsKeepTheirStatus() throws Exception {
        mockMvc.perform(get("/missing"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Paint 7 not found"))
                .andExpect(jsonPath("$.path").value("/missing"));
    }
}
