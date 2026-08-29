package com.psw.gateway.controller;

import com.psw.common.enums.AlertSeverity;
import com.psw.common.enums.Services;
import com.psw.gateway.model.AlertRecord;
import com.psw.gateway.model.RequestContext;
import com.psw.gateway.utility.ExceptionParserUtil;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;

import java.time.Instant;
import java.util.UUID;

@ControllerAdvice
public class GwExceptionHandler {
    private final ExceptionParserUtil parser;

    public GwExceptionHandler (ExceptionParserUtil parser) { this.parser = parser; }

    // Global cleanup for GW originated unexpected errors
    @ExceptionHandler(Exception.class)
    public void GwCleanupHandler (Exception e,
                                  HttpServletRequest request){
        RequestContext ctx = (RequestContext) request.getAttribute("context");
        ctx.setStatus(500);
        ctx.setResponseBody("Internal server error");
        ctx.getAlerts().add(new AlertRecord(
                UUID.randomUUID(),
                ctx.getRequestId(),
                null,
                Instant.now(),
                AlertSeverity.MAJOR,
                Services.GATEWAY,
                "Unknown exception thrown",
                parser.exceptionParser(e)
        ));
    }
}
