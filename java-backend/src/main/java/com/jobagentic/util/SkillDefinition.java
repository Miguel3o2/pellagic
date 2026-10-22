package com.jobagentic.util;

import lombok.AllArgsConstructor;
import lombok.Data;

@Data
@AllArgsConstructor
public class SkillDefinition {
    private String term;
    private String[] aliases;
    private String family;
}
