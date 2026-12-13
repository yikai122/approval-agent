package com.approval.common;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class CsvExporterTest {

    @Test
    void quotesAndEscapesFormulaPrefixes() {
        assertThat(CsvExporter.cell("=SUM(1,1)")).isEqualTo("\"'=SUM(1,1)\"");
        assertThat(CsvExporter.cell("+cmd")).isEqualTo("\"'+cmd\"");
        assertThat(CsvExporter.cell("-1")).isEqualTo("\"'-1\"");
        assertThat(CsvExporter.cell("@x")).isEqualTo("\"'@x\"");
    }

    @Test
    void quotesCommasAndDoubleQuotes() {
        assertThat(CsvExporter.cell("a,b")).isEqualTo("\"a,b\"");
        assertThat(CsvExporter.cell("a\"b")).isEqualTo("\"a\"\"b\"");
        assertThat(CsvExporter.cell(null)).isEqualTo("\"\"");
    }
}
