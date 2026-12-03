package pe.net.ws.kpiweb.features.kpi.community.model;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class CommunityManagerOfficialReportTest {
    @Test public void twoDailyAccountsAreCountedAcrossTheApprovedSixDayPlan() {
        CommunityManagerOfficialReport report = new CommunityManagerOfficialReport();
        for (int i = 0; i < 6; i++) {
            CommunityManagerOfficialReport.Day day = new CommunityManagerOfficialReport.Day();
            day.registered = true;
            day.counts[0] = 2;
            day.counts[9] = 4;
            report.days.add(day);
        }
        assertEquals(12, report.completedFor(0));
        assertEquals(24, report.completedFor(1));
        assertEquals(100, report.actualPercentFor(0));
        assertEquals(100, report.actualPercentFor(1));
    }
}
