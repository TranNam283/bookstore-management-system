package com.bookstore.backend.controller;

import static org.hamcrest.Matchers.greaterThan;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class ProvinceControllerTest {

  private final MockMvc mockMvc =
      MockMvcBuilders.standaloneSetup(new ProvinceController(new ObjectMapper())).build();

  @Test
  void getProvinces_shouldReturnBundledProvincesWithWards() throws Exception {
    mockMvc
        .perform(get("/api/province"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.success").value(true))
        .andExpect(jsonPath("$.data.length()").value(34))
        .andExpect(jsonPath("$.data[0].province").value("Hà Nội"))
        .andExpect(jsonPath("$.data[0].wards.length()").value(greaterThan(0)))
        .andExpect(jsonPath("$.data[0].wards[0].name").isString());
  }
}
