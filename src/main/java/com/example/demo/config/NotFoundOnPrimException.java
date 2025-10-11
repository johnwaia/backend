package com.example.demo.config;

public class NotFoundOnPrimException extends RuntimeException {
    private final String body;

    public NotFoundOnPrimException(String body) {
        super("PRIM 404 NOT_FOUND");
        this.body = body;
    }

    public String getBody() {
        return body;
    }
}
