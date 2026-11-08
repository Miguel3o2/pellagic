package com.jobagentic.service.application;

import java.util.List;

/** The submit policy's answer, with every reason it refused. */
public record SubmitDecision(boolean allowed, List<String> reasons) {

    public SubmitDecision {
        reasons = reasons == null ? List.of() : List.copyOf(reasons);
    }

    public static SubmitDecision permit() {
        return new SubmitDecision(true, List.of());
    }

    public static SubmitDecision denied(String reason) {
        return new SubmitDecision(false, List.of(reason));
    }

    public static SubmitDecision denied(List<String> reasons) {
        return new SubmitDecision(false, reasons);
    }
}
