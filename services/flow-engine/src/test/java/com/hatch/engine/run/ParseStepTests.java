package com.hatch.engine.run;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.hatch.events.flow.ParseNode;
import com.hatch.events.flow.ParseNode.Kind;
import com.hatch.events.flow.Position;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class ParseStepTests {

    @Test
    void readsTheFirstNumberInTheText() {
        assertThat(find(Kind.NUMBER, "we'll be 4 of us")).contains("4");
        assertThat(find(Kind.NUMBER, "12 adults and 3 kids")).contains("12");
    }

    @Test
    void readsThousandsDecimalsAndNegatives() {
        assertThat(find(Kind.NUMBER, "about 1,200 please")).contains("1200");
        assertThat(find(Kind.NUMBER, "2.5 kilos")).contains("2.5");
        assertThat(find(Kind.NUMBER, "-3 degrees")).contains("-3");
    }

    @Test
    void endsANumberAtACommaThatIsNotBetweenThousands() {
        assertThat(find(Kind.NUMBER, "4,5 people")).contains("4");
    }

    @Test
    void findsNoNumberInWords() {
        assertThat(find(Kind.NUMBER, "lots")).isEmpty();
    }

    @Test
    void findsTheFirstEmailWithoutTheFullStopAfterIt() {
        assertThat(find(Kind.EMAIL, "it's Sam.Smith+cafe@example.co.uk. Thanks!")).contains("Sam.Smith+cafe@example.co.uk");
    }

    @Test
    void findsNoEmailWithoutADomain() {
        assertThat(find(Kind.EMAIL, "sam@home")).isEmpty();
    }

    @Test
    void readsYesOrNoFromTheFirstWordThatMeansEither() {
        assertThat(find(Kind.YES_NO, "Yeah, sure!")).contains("yes");
        assertThat(find(Kind.YES_NO, "nah maybe later")).contains("no");
        assertThat(find(Kind.YES_NO, "OK")).contains("yes");
        assertThat(find(Kind.YES_NO, "yeah nah")).contains("yes");
    }

    @Test
    void readsOnlyWholeWords() {
        assertThat(find(Kind.YES_NO, "I know, yesterday")).isEmpty();
    }

    @Test
    void findsNeitherWhenNotComesFirst() {
        assertThat(find(Kind.YES_NO, "not sure")).isEmpty();
    }

    @Test
    void failsWhenItDoesNotSayWhatToLookFor() {
        assertThatThrownBy(() -> find(null, "4")).isInstanceOf(FlowRunFailedException.class).hasMessage("Parse p1 doesn't say what to look for");
    }

    private static Optional<String> find(Kind kind, String text) {
        return ParseStep.find(new ParseNode("p1", new Position(0, 0), "answer", kind, "found"), text);
    }
}
