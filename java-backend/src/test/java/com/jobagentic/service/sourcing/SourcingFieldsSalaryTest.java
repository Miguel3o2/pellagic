package com.jobagentic.service.sourcing;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * The salary reader is intentionally conservative: it may leave a range out of
 * the filter, but it must never invent a currency or a pay period.
 */
class SourcingFieldsSalaryTest {

    @Test
    void readsASymbolRangeWithAnExplicitPeriod() {
        SourcingFields.Salary salary =
            SourcingFields.parseSalaryText("£45,000 - £55,000 per year");

        assertEquals(new BigDecimal("45000.00"), salary.min());
        assertEquals(new BigDecimal("55000.00"), salary.max());
        assertEquals("GBP", salary.currency());
        assertEquals("YEAR", salary.period());
        assertEquals("£45,000 - £55,000 per year", salary.text());
    }

    @Test
    void readsShorthandThousands() {
        SourcingFields.Salary salary =
            SourcingFields.parseSalaryText("€45k - €55k per annum");

        assertEquals(new BigDecimal("45000.00"), salary.min());
        assertEquals(new BigDecimal("55000.00"), salary.max());
        assertEquals("EUR", salary.currency());
        assertEquals("YEAR", salary.period());
    }

    @Test
    void readsADecimalCommaWithAShorthandSuffix() {
        SourcingFields.Salary salary =
            SourcingFields.parseSalaryText("$35,3k - $52k");

        assertEquals(new BigDecimal("35300.00"), salary.min());
        assertEquals(new BigDecimal("52000.00"), salary.max());
        assertNull(salary.currency(), "a bare $ is not enough to name a currency");
        assertNull(salary.period(), "without a period the range is not annualised");
    }

    @Test
    void readsAnUpperBoundWithoutInventingALowerOne() {
        SourcingFields.Salary salary =
            SourcingFields.parseSalaryText("Up to £60,000 per year");

        assertNull(salary.min());
        assertEquals(new BigDecimal("60000.00"), salary.max());
        assertEquals("GBP", salary.currency());
        assertEquals("YEAR", salary.period());
    }

    @Test
    void leavesWordingWithoutNumbersAlone() {
        SourcingFields.Salary salary = SourcingFields.parseSalaryText("Competitive");

        assertEquals("Competitive", salary.text());
        assertNull(salary.min());
        assertNull(salary.max());
        assertNull(salary.currency());
        assertNull(salary.period());
    }

    @Test
    void understandsProviderPeriodCodes() {
        assertEquals("YEAR", SourcingFields.salaryPeriod("Y"));
        assertEquals("MONTH", SourcingFields.salaryPeriod("M"));
        assertEquals("WEEK", SourcingFields.salaryPeriod("W"));
        assertEquals("DAY", SourcingFields.salaryPeriod("D"));
        assertEquals("HOUR", SourcingFields.salaryPeriod("H"));
        assertEquals("YEAR", SourcingFields.salaryPeriod("1 YEAR"));
        assertEquals("YEAR", SourcingFields.salaryPeriod("per-year-salary"));
        assertEquals("HOUR", SourcingFields.salaryPeriod("per-hour-wage"));
        assertNull(SourcingFields.salaryPeriod("NONE"));
    }

    @Test
    void aBareDollarIsNotAssumedToBeUsd() {
        assertNull(SourcingFields.salaryCurrency("$120,000 per year"));
        assertEquals("USD", SourcingFields.salaryCurrency("US$120,000 per year"));
        assertEquals("CAD", SourcingFields.salaryCurrency("C$120,000 per year"));
        assertEquals("USD", SourcingFields.salaryCurrency("USD 120,000 per year"));
    }
}
