package com.fgd.util;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class JsonUtilTest {

    @Test
    void escapesQuotesAndNewlines() {
        assertThat(JsonUtil.escape("a\"b\nc")).isEqualTo("a\\\"b\\nc");
    }

    @Test
    void escapesOtherControlCharacters() {
        assertThat(JsonUtil.escape("\u001b[31m\b")).isEqualTo("\\u001b[31m\\u0008");
    }
}
