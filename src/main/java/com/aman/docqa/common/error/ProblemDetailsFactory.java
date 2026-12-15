package com.aman.docqa.common.error;

import java.net.URI;
import java.util.UUID;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.stereotype.Component;

@Component
public class ProblemDetailsFactory {

    public static final String TRACE_ID_ATTRIBUTE = ProblemDetailsFactory.class.getName() + ".traceId";

    public ProblemDetail create(
            HttpStatusCode status,
            String errorCode,
            String title,
            String detail,
            HttpServletRequest request) {
        var problemDetail = ProblemDetail.forStatusAndDetail(status, detail);
        problemDetail.setType(URI.create("https://docqa.example/errors/" + errorCode.toLowerCase().replace('_', '-')));
        problemDetail.setTitle(title);
        problemDetail.setInstance(URI.create(request.getRequestURI()));
        problemDetail.setProperty("errorCode", errorCode);
        problemDetail.setProperty("traceId", traceId(request));
        return problemDetail;
    }

    private String traceId(HttpServletRequest request) {
        var traceId = (String) request.getAttribute(TRACE_ID_ATTRIBUTE);
        if (traceId == null) {
            traceId = UUID.randomUUID().toString();
            request.setAttribute(TRACE_ID_ATTRIBUTE, traceId);
        }
        return traceId;
    }
}
