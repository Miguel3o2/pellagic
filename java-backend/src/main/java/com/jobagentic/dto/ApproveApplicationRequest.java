package com.jobagentic.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * The review screen's confirmation of sensitive and legal answers.
 *
 * <p>The indexes name entries in the frozen packet's answer list. Only
 * sensitive or legal entries are affected; an index for an ordinary answer is
 * ignored rather than treated as a bulk approval.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ApproveApplicationRequest {

    private List<Integer> confirmedAnswers;
}
