package com.hatch.engine.run;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.hatch.events.flow.ConditionNode;
import com.hatch.events.flow.ConditionNode.Operator;
import com.hatch.events.flow.Position;
import org.junit.jupiter.api.Test;

class ConditionStepTests {

    @Test
    void isMatchesWhateverTheCaseAndTheSpacesAround() {
        assertThat(ConditionStep.holds(condition(Operator.IS, "Yes"), "  YES ")).isTrue();
        assertThat(ConditionStep.holds(condition(Operator.IS, "yes"), "yes please")).isFalse();
    }

    @Test
    void isNotIsTheOppositeOfIs() {
        assertThat(ConditionStep.holds(condition(Operator.IS_NOT, "yes"), "no")).isTrue();
        assertThat(ConditionStep.holds(condition(Operator.IS_NOT, "yes"), " Yes")).isFalse();
    }

    @Test
    void containsFindsTheValueAnywhereInTheAnswer() {
        assertThat(ConditionStep.holds(condition(Operator.CONTAINS, "no"), "No thanks")).isTrue();
        assertThat(ConditionStep.holds(condition(Operator.CONTAINS, "refund"), "where's my order?")).isFalse();
    }

    @Test
    void countsAnAnswerOfOnlySpacesAsEmpty() {
        assertThat(ConditionStep.holds(condition(Operator.IS_EMPTY, null), "   ")).isTrue();
        assertThat(ConditionStep.holds(condition(Operator.IS_NOT_EMPTY, null), "   ")).isFalse();
        assertThat(ConditionStep.holds(condition(Operator.IS_NOT_EMPTY, null), "Sam")).isTrue();
    }

    @Test
    void greaterThanReadsTheFirstNumberInTheAnswer() {
        assertThat(ConditionStep.holds(condition(Operator.GREATER_THAN, "8"), "we'll be 12 of us, maybe 4 kids")).isTrue();
        assertThat(ConditionStep.holds(condition(Operator.GREATER_THAN, "8"), "just 4")).isFalse();
        assertThat(ConditionStep.holds(condition(Operator.GREATER_THAN, "8"), "8")).isFalse();
    }

    @Test
    void lessThanComparesDecimalsAndNegatives() {
        assertThat(ConditionStep.holds(condition(Operator.LESS_THAN, "2.5"), "2.25 kg")).isTrue();
        assertThat(ConditionStep.holds(condition(Operator.LESS_THAN, "0"), "-3 degrees")).isTrue();
    }

    @Test
    void anAnswerWithoutANumberIsNeitherGreaterNorLess() {
        assertThat(ConditionStep.holds(condition(Operator.GREATER_THAN, "8"), "lots")).isFalse();
        assertThat(ConditionStep.holds(condition(Operator.LESS_THAN, "8"), "lots")).isFalse();
    }

    @Test
    void failsTheRunWhenTheValueIsNotANumber() {
        assertThatThrownBy(() -> ConditionStep.holds(condition(Operator.GREATER_THAN, "eight"), "12")).isInstanceOf(FlowRunFailedException.class).hasMessage("Condition c1 compares with 'eight', which isn't a number");
    }

    private static ConditionNode condition(Operator operator, String value) {
        return new ConditionNode("c1", new Position(0, 0), "answer", operator, value);
    }
}
