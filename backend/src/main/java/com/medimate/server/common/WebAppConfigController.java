package com.medimate.server.common;

import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.core.env.Environment;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 시연용 웹앱(/app/)이 처음에 읽는 설정. Firebase 웹 로그인 값은 소스에 두지 않고 서버 환경변수에서 준다.
 * FIREBASE_WEB_API_KEY 등이 없으면 firebase가 null이고, 웹앱은 로그인 없이 동작한다
 * (서버 로그인 확인이 꺼져 있을 때만 API가 받아 준다).
 */
@RestController
public class WebAppConfigController {

    private final Environment env;

    public WebAppConfigController(Environment env) {
        this.env = env;
    }

    @GetMapping("/web/config")
    public Map<String, Object> config() {
        Map<String, Object> out = new LinkedHashMap<>();
        String apiKey = value("FIREBASE_WEB_API_KEY");
        // 서버 로그인 확인과 같은 프로젝트 (medimate.auth.firebase-project-id = FIREBASE_PROJECT_ID)
        String projectId = value("medimate.auth.firebase-project-id");
        if (apiKey == null || projectId == null) {
            out.put("firebase", null);
        } else {
            Map<String, String> firebase = new LinkedHashMap<>();
            firebase.put("apiKey", apiKey);
            firebase.put("authDomain", orDefault(value("FIREBASE_WEB_AUTH_DOMAIN"), projectId + ".firebaseapp.com"));
            firebase.put("projectId", projectId);
            String appId = value("FIREBASE_WEB_APP_ID");
            if (appId != null) {
                firebase.put("appId", appId);
            }
            out.put("firebase", firebase);
        }
        return out;
    }

    private String value(String name) {
        String v = env.getProperty(name);
        return v == null || v.isBlank() ? null : v.trim();
    }

    private static String orDefault(String v, String fallback) {
        return v == null ? fallback : v;
    }
}
