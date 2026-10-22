package com.jobagentic.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * A claimed task with the application it will send. This is the browser's whole
 * instruction: the frozen packet, the hash that authorises it, and the URL to
 * open.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AutomationTaskDetailResponse {

    private ApplicationTaskResponse task;

    private ApplicationRunDetailResponse application;
}
