package com.jobagentic.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AxisScore {
    private AxisKey key;
    private String label;
    private int score;
    private double weight;
    private String rationale;
}
