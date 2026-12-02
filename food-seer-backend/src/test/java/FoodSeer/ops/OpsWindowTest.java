package FoodSeer.ops;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.LocalDateTime;

import org.junit.jupiter.api.Test;

class OpsWindowTest {

    private static final LocalDateTime NOW = LocalDateTime.of( 2026, 11, 30, 14, 25, 7 );

    @Test
    void boundsAreComputedFromNow () {
        assertEquals( LocalDateTime.of( 2026, 11, 30, 0, 0 ), OpsWindow.TODAY.from( NOW ) );
        assertEquals( LocalDateTime.of( 2026, 11, 29, 14, 25, 7 ), OpsWindow.H24.from( NOW ) );
        assertEquals( LocalDateTime.of( 2026, 11, 24, 0, 0 ), OpsWindow.D7.from( NOW ) );
    }

    @Test
    void parsesTheQueryValues () {
        assertEquals( OpsWindow.TODAY, OpsWindow.parse( "today" ) );
        assertEquals( OpsWindow.H24, OpsWindow.parse( "24H" ) );
        assertEquals( OpsWindow.D7, OpsWindow.parse( " 7d " ) );
        assertEquals( OpsWindow.TODAY, OpsWindow.parse( null ) );
        assertEquals( OpsWindow.TODAY, OpsWindow.parse( "" ) );
    }

    @Test
    void rejectsAnythingElse () {
        assertThrows( IllegalArgumentException.class, () -> OpsWindow.parse( "week" ) );
    }
}
