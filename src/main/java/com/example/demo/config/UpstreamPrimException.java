package com.example.demo.config;

public class UpstreamPrimException extends RuntimeException {
    private final String body;

    public UpstreamPrimException(String body) {
        super("PRIM 5xx Upstream Error");
        this.body = body;
    }

    public String getBody() {
        return body;
    }
}
