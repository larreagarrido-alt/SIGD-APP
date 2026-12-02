package pe.net.ws.kpiweb.features.account;

import org.junit.Test;

import java.util.List;

import static org.junit.Assert.assertEquals;

public class CenteredFlowLayoutTest {

    @Test
    public void fitsTwoBadgesOnSingleCenteredRowForStandardScreen() {
        // E.g. 360dp phone card inner width ~288dp, gap 8dp, badges 110 + 90 = 208 <= 288
        List<CenteredFlowLayout.RowLayout> rows = CenteredFlowLayout.computeRows(
                new int[]{110, 90},
                new int[]{32, 32},
                288,
                8
        );
        assertEquals(1, rows.size());
        assertEquals(0, rows.get(0).startIndex);
        assertEquals(2, rows.get(0).endIndex);
        assertEquals(208, rows.get(0).width);
        // Centered symmetrically inside 288: (288 - 208) / 2 = 40
        assertEquals(40, CenteredFlowLayout.centeredRowStart(0, 288, rows.get(0).width));
    }

    @Test
    public void wrapsBadgesIntoTwoIndependentlyCenteredRowsOnSmallScreenOrLargeFont() {
        // Narrow phone or large accessibility font: badges 180 + 8 + 150 = 338 > 256
        List<CenteredFlowLayout.RowLayout> rows = CenteredFlowLayout.computeRows(
                new int[]{180, 150},
                new int[]{42, 42},
                256,
                8
        );
        assertEquals(2, rows.size());
        assertEquals(180, rows.get(0).width);
        assertEquals(150, rows.get(1).width);
        // Row 1 centered: (256 - 180) / 2 = 38; Row 2 centered: (256 - 150) / 2 = 53
        assertEquals(38, CenteredFlowLayout.centeredRowStart(0, 256, rows.get(0).width));
        assertEquals(53, CenteredFlowLayout.centeredRowStart(0, 256, rows.get(1).width));
    }

    @Test
    public void keepsSymmetricCenteringWithNonZeroPadding() {
        assertEquals(66, CenteredFlowLayout.centeredRowStart(16, 200, 100));
        // If a single badge equals full width, start is paddingLeft without negative offset.
        assertEquals(16, CenteredFlowLayout.centeredRowStart(16, 200, 200));
        assertEquals(16, CenteredFlowLayout.centeredRowStart(16, 200, 240));
    }
}
