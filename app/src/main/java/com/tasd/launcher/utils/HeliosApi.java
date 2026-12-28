package com.tasd.launcher.utils;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

public final class HeliosApi {
    private static final String BASE_URL = "http://192.168.1.100:10001/dev-api";
    private final String username;
    private final String password;
    private String token;

    public HeliosApi(String username, String password) {
        this.username = username;
        this.password = password;
    }

    public synchronized JSONObject get(String path) throws Exception {
        return authorized(path, null);
    }

    public synchronized JSONObject post(String path, JSONObject body) throws Exception {
        return authorized(path, body);
    }

    private JSONObject authorized(String path, JSONObject body) throws Exception {
        if (token == null) login();
        JSONObject response = request(path, body);
        if (response.optInt("code") == 401) {
            login();
            response = request(path, body);
        }
        if (response.optInt("code") != 200)
            throw new IOException("Helios API error: " + response.optInt("code"));
        return response;
    }

    private void login() throws Exception {
        token = null;
        if (username.isEmpty() || password.isEmpty())
            throw new IOException("Configure Helios account in local.properties");
        JSONObject credentials = new JSONObject()
                .put("username", username)
                .put("password", password);
        JSONObject response = request("/login", credentials);
        if (response.optInt("code") != 200 || response.optString("token").isEmpty())
            throw new IOException("Helios login error: " + response.optInt("code"));
        token = response.getString("token");
    }

    private JSONObject request(String path, JSONObject body) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(BASE_URL + path).openConnection();
        conn.setConnectTimeout(5000);
        conn.setReadTimeout(5000);
        conn.setInstanceFollowRedirects(false);
        try {
            if (token != null) conn.setRequestProperty("Authorization", "Bearer " + token);
            if (body != null) {
                conn.setRequestMethod("POST");
                conn.setDoOutput(true);
                conn.setRequestProperty("Content-Type", "application/json");
                try (OutputStream out = conn.getOutputStream()) {
                    out.write(body.toString().getBytes(StandardCharsets.UTF_8));
                }
            }
            if (conn.getResponseCode() == 401) return new JSONObject().put("code", 401);
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8))) {
                StringBuilder json = new StringBuilder();
                String line;
                while ((line = reader.readLine()) != null) json.append(line);
                return new JSONObject(json.toString());
            }
        } finally {
            conn.disconnect();
        }
    }
}
