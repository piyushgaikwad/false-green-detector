package com.fgd.config;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CLIParserTest {

    private static void assertRejected(String flag, String value) {
        assertThatThrownBy(() -> CLIParser.parse(new String[] {"--commit", "abc", flag, value}))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining(flag);
    }

    @Test
    void rejectsInvalidErrorPattern() {
        assertRejected("--error-pattern", "([");
    }
}
