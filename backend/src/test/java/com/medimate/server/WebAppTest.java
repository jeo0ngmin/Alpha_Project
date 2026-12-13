package com.medimate.server;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.forwardedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

/** 시연용 웹앱(/app/)과 그 설정(/web/config). 로그인 확인이 켜져 있어도 웹앱 파일은 열린다. */
@SpringBootTest
@AutoConfigureMockMvc
class WebAppTest {

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry r) {
        r.add("medimate.auth.firebase-project-id", () -> "medimate-test");
        r.add("FIREBASE_WEB_API_KEY", () -> "web-key");
        r.add("medimate.pill.base-url", () -> "http://127.0.0.1:1");
    }

    @Autowired
    MockMvc mvc;

    @Test
    void 웹앱_첫_화면을_준다() throws Exception {
        mvc.perform(get("/")).andExpect(redirectedUrl("/app/"));
        mvc.perform(get("/app/")).andExpect(forwardedUrl("/app/index.html"));
        mvc.perform(get("/app/index.html")).andExpect(status().isOk())
                .andExpect(content().string(containsString("app.js")));
        mvc.perform(get("/app/app.js")).andExpect(status().isOk());
    }

    @Test
    void 로그인_설정을_서버_환경에서_준다() throws Exception {
        mvc.perform(get("/web/config")).andExpect(status().isOk())
                .andExpect(jsonPath("$.firebase.apiKey").value("web-key"))
                .andExpect(jsonPath("$.firebase.projectId").value("medimate-test"))
                .andExpect(jsonPath("$.firebase.authDomain").value("medimate-test.firebaseapp.com"));
    }

    @Test
    void API는_여전히_로그인이_필요하다() throws Exception {
        mvc.perform(get("/pill-identification/abc")).andExpect(status().isUnauthorized());
    }
}
