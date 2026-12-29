package ru.artemzozula.mobileindicator;

import java.util.Arrays;
import java.util.Collections;

import org.junit.Test;

import static org.junit.Assert.*;
import static ru.artemzozula.mobileindicator.Survey.*;
import static ru.artemzozula.mobileindicator.MonitorService.HttpsResult;

public class SurveyTest {
    private static WifiLink link(int dbm) { return new WifiLink(dbm, 2412, 1, 72); }

    private static Sample sample(int dbm, int a, int b) {
        return new Sample(100, Signal.collect(Arrays.asList(link(dbm), link(dbm), link(dbm))),
                new HttpsResult(a, 252), new HttpsResult(b, 101));
    }

    @Test public void medianIgnoresUnknownSignalAndRecordsBandChange() {
        Signal result = Signal.collect(Arrays.asList(link(-127), link(-83), link(-61), link(0),
                new WifiLink(-60, 5180, 36, 144)));
        assertTrue(result.known());
        assertEquals(-61, result.dbm());
        assertEquals(-83, result.low());
        assertEquals(-60, result.high());
        assertEquals(3, result.count());
        assertEquals(36, result.channel());
        assertTrue(result.switched());
        assertEquals("5 ГГц", result.band());
        assertEquals("6 ГГц", Signal.band(5955));
        assertEquals(-62, Signal.collect(Arrays.asList(link(-90), link(-61), link(-63), link(-60))).dbm());
    }

    @Test public void sparseDataIsNotPresentedAsGoodCoverage() {
        assertFalse(Signal.collect(Collections.emptyList()).known());
        assertFalse(Signal.collect(Arrays.asList(link(0), link(-42), link(-56))).known());
        Survey report = manual(1).with(Room.START, sample(-127, 200, 200));
        assertNull(report.weakest());
        assertFalse(report.verdict().contains("норме"));
        assertTrue(report.advice().contains("недостаточно") || report.advice().contains("не передал"));
    }

    @Test public void riskThresholdsAreInclusive() {
        assertFalse(sample(-67, 200, 200).signal().marginal());
        assertTrue(sample(-68, 200, 200).signal().marginal());
        assertFalse(sample(-75, 200, 200).signal().weak());
        assertTrue(sample(-76, 200, 200).signal().weak());
    }

    @Test public void serverErrorsAndMissingRepliesAreNotFullSuccess() {
        assertEquals(Reach.NONE, sample(-40, -1, -1).reach());
        assertEquals(Reach.YANDEX, sample(-40, -1, 302).reach());
        assertEquals(Reach.SOJKA, sample(-40, 200, -1).reach());
        assertEquals(Reach.ERROR, sample(-40, 503, 200).reach());
        assertEquals(Reach.ERROR, sample(-40, 200, 500).reach());
        assertEquals(Reach.ERROR, sample(-40, 403, 302).reach());
        Survey error = manual(1).with(Room.START, sample(-40, 403, 302));
        assertEquals(1, error.reached());
        assertTrue(error.hasErrors());
        assertEquals("Сервер вернул ошибку", error.verdict());
        Survey survey = manual(1).with(Room.START, sample(-50, 204, 200))
                .with(Room.HALL, sample(-60, -1, -1));
        assertEquals(1, survey.reached());
        assertTrue(survey.advice().contains("Прихожая"));
    }

    @Test public void firstMeasurementSurvivesRetestsAndJsonRoundTrip() throws Exception {
        Survey original = manual(2).with(Room.START, sample(-49, 200, 200))
                .with(Room.OFFICE, sample(-83, 200, 200));
        assertEquals(Room.OFFICE, original.weakest().room());
        assertTrue(original.advice().contains("Кабинет"));
        Survey improved = original.with(Room.OFFICE, sample(-66, 200, 200))
                .with(Room.OFFICE, sample(-63, 200, 200));
        assertEquals("+20 дБ", improved.find(Room.OFFICE).difference());
        assertEquals(2, improved.points().size());
        assertEquals(2, improved.reached());
        assertEquals("Связь в норме", improved.verdict());
        assertEquals(2, original.reached());
        assertEquals(improved, Survey.parse(improved.json().toString()));
        assertEquals("", original.find(Room.OFFICE).difference());
        assertFalse(improved.installed());
    }

    @Test public void reportHasNoNetworkIdentifiersOrCredentials() throws Exception {
        Survey report = new Survey(123, "Tenda AX12 Pro", "WAN", true, false, Collections.emptyList());
        for (Room room : Room.values()) report = report.with(room, sample(-70, 200, 302));
        assertTrue(report.installed());
        String json = report.json().toString();
        for (String key : new String[]{"ssid", "gateway", "password", "label", "token", "address", "handle"})
            assertFalse(json.contains(key));
        assertEquals(report, Survey.parse(json));
    }

    @Test public void networkChangesInvalidateMeasurementsEvenBehindTheSameGateway() {
        SurveyRun.Target home = new SurveyRun.Target(1, "gateway", "Home");
        assertTrue(home.matches(new SurveyRun.Target(1, "gateway", "Home")));
        assertFalse(home.matches(new SurveyRun.Target(2, "gateway", "Home")));
        assertFalse(home.matches(new SurveyRun.Target(1, "other", "Home")));
        assertFalse(home.matches(new SurveyRun.Target(1, "gateway", "Guest")));
        assertFalse(home.matches(new SurveyRun.Target(1, "gateway", "")));
        assertFalse(home.matches(null));
        assertTrue(new SurveyRun.Target(1, "gateway", "").matches(home));
    }
}
