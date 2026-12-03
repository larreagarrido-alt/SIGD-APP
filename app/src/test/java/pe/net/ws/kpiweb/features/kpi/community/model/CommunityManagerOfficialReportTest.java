package pe.net.ws.kpiweb.features.kpi.community.model;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class CommunityManagerOfficialReportTest {
    @Test public void dailyDistributionMatchesTheEightApprovedWeeklyGoals() {
        int[] activityTotals = new int[CommunityManagerOfficialReport.ACTIVITIES.length];
        for (int[] day : CommunityManagerOfficialReport.DAILY_ACTIVITY_GOALS)
            for (int i = 0; i < activityTotals.length; i++) activityTotals[i] += day[i];
        int[] fields = {0, 9, 3, 1, 2, 5, 6, 8};
        int[] official = {12, 20, 3, 20, 20, 4, 3, 6};
        for (int i = 0; i < fields.length; i++)
            assertEquals("Meta semanal de " + CommunityManagerOfficialReport.INDICATORS[i],
                    official[i], activityTotals[fields[i]]);
        assertEquals(2, activityTotals[7]); // Sesiones fotográficas: martes y jueves.
        assertEquals(100, CommunityManagerOfficialReport.MONTHLY_ACTIVITY_GOALS[1]);
        assertEquals(100, CommunityManagerOfficialReport.MONTHLY_ACTIVITY_GOALS[2]);
    }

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
