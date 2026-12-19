package com.example.jaehaeieum.farmer;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import com.example.jaehaeieum.TestcontainersConfiguration;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class FarmerProfileTest {

    @Autowired MockMvc mvc;

    @Test
    void 신고자_프로필과_밭_이름을_DB에_저장하고_조회_수정_삭제한다() throws Exception {
        String farmerId = "test-farmer-db";

        mvc.perform(get("/api/farmers/{farmerId}/profile", farmerId))
                .andExpect(status().isNotFound());

        String payload = """
                {
                  "name": "홍길동",
                  "phone": "010-1234-5678",
                  "birthDate": "680514",
                  "verified": true,
                  "bankName": "NH농협은행",
                  "accountNumber": "302-0123-4567-81",
                  "agreedPrivacy": true,
                  "agreedRegistry": true,
                  "agreedBank": true,
                  "registryLinked": true,
                  "parcels": [
                    {
                      "id": "demo-namwon",
                      "name": "만이밭",
                      "address": "제주특별자치도 서귀포시 남원읍 가상 농지 1",
                      "region": "남원읍",
                      "cropType": "노지감귤",
                      "cultivationAreaM2": 3300
                    },
                    {
                      "id": "demo-pyoseon",
                      "name": "표선면 밭",
                      "address": "제주특별자치도 서귀포시 표선면 가상 농지 2",
                      "region": "표선면",
                      "cropType": "월동무",
                      "cultivationAreaM2": 2400
                    }
                  ]
                }
                """;

        mvc.perform(put("/api/farmers/{farmerId}/profile", farmerId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("홍길동"))
                .andExpect(jsonPath("$.parcels.length()").value(2))
                .andExpect(jsonPath("$.parcels[0].name").value("만이밭"));

        mvc.perform(get("/api/farmers/{farmerId}/profile", farmerId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.parcels[0].name").value("만이밭"))
                .andExpect(jsonPath("$.parcels[1].region").value("표선면"));

        mvc.perform(patch("/api/farmers/{farmerId}/profile/farmlands/{parcelId}", farmerId, "demo-namwon")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "name": "감귤 큰밭" }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.parcels[0].name").value("감귤 큰밭"));

        mvc.perform(patch("/api/farmers/{farmerId}/profile/farmlands/{parcelId}", farmerId, "demo-namwon")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "name": "   " }
                                """))
                .andExpect(status().isBadRequest());

        mvc.perform(patch("/api/farmers/{farmerId}/profile/farmlands/{parcelId}", farmerId, "no-such-parcel")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "name": "새 이름" }
                                """))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));

        mvc.perform(delete("/api/farmers/{farmerId}/profile", farmerId))
                .andExpect(status().isNoContent());

        mvc.perform(get("/api/farmers/{farmerId}/profile", farmerId))
                .andExpect(status().isNotFound());
    }
}
