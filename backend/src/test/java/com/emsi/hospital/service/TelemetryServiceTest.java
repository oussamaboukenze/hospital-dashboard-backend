package com.emsi.hospital.service;

import com.emsi.hospital.dto.TelemetryMessage;
import com.emsi.hospital.model.Alert;
import com.emsi.hospital.model.AlertStatus;
import com.emsi.hospital.model.Refrigerator;
import com.emsi.hospital.model.SensorReading;
import com.emsi.hospital.repository.AlertRepository;
import com.emsi.hospital.repository.RefrigeratorRepository;
import com.emsi.hospital.repository.SensorReadingRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.messaging.simp.SimpMessagingTemplate;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class TelemetryServiceTest {

    private static final String DEVICE = "FRIDGE-001";
    private static final Instant T0 = Instant.parse("2026-01-01T10:00:00Z");

    @Mock
    private RefrigeratorRepository refrigeratorRepository;
    @Mock
    private SensorReadingRepository readingRepository;
    @Mock
    private AlertRepository alertRepository;
    @Mock
    private SimpMessagingTemplate messagingTemplate;

    private TelemetryService service;
    private Refrigerator fridge;

    @BeforeEach
    void setUp() {
        service = new TelemetryService(refrigeratorRepository, readingRepository, alertRepository, messagingTemplate);

        fridge = new Refrigerator();
        fridge.setDeviceId(DEVICE);
        fridge.setMinTemperature(2.0);
        fridge.setMaxTemperature(8.0);

        lenient().when(refrigeratorRepository.findByDeviceId(DEVICE)).thenReturn(Optional.of(fridge));
        lenient().when(refrigeratorRepository.save(any())).thenAnswer(call -> call.getArgument(0));
        lenient().when(readingRepository.save(any())).thenAnswer(call -> call.getArgument(0));
        lenient().when(alertRepository.save(any())).thenAnswer(call -> call.getArgument(0));
    }

    @ParameterizedTest(name = "{0} C donne {1}")
    @CsvSource({
            "5.0, OK",
            "2.0, OK",
            "8.0, OK",
            "9.0, WARNING",
            "10.0, WARNING",
            "10.1, CRITICAL",
            "1.0, WARNING",
            "-1.0, CRITICAL"
    })
    void calculeLeStatutSelonLaPlage(double temperature, String attendu) {
        service.ingest(message(DEVICE, temperature), "topic");

        assertThat(fridge.getStatus()).isEqualTo(attendu);
        assertThat(fridge.getLastTemperature()).isEqualTo(temperature);
    }

    @Test
    void creeEtDiffuseUneAlerteQuandLaTemperatureSortDeLaPlage() {
        service.ingest(message(DEVICE, 12.0), "topic");

        Alert alert = alerteEnregistree();
        assertThat(alert.getType()).isEqualTo("TEMPERATURE");
        assertThat(alert.getSeverity()).isEqualTo("CRITICAL");
        assertThat(alert.isResolved()).isFalse();
        verify(messagingTemplate).convertAndSend(eq("/topic/alerts"), any(Object.class));
    }

    @Test
    void metAJourLAlerteOuverteAuLieuDeLaDupliquer() {
        Alert ouverte = new Alert();
        ouverte.setId(7L);
        ouverte.setCreatedAt(T0);
        lenient().when(alertRepository.findTopByDeviceIdAndTypeAndResolvedFalseOrderByCreatedAtDesc(DEVICE, "TEMPERATURE"))
                .thenReturn(Optional.of(ouverte));

        service.ingest(message(DEVICE, 9.0), "topic");

        Alert alert = alerteEnregistree();
        assertThat(alert).isSameAs(ouverte);
        assertThat(alert.getCreatedAt()).isEqualTo(T0);
        assertThat(alert.getSeverity()).isEqualTo("WARNING");
    }

    @Test
    void previentAvantLeDepassementQuandLaTemperatureMonte() {
        // +0,2 C par minute, 7 C maintenant : 8 C dans 5 minutes.
        historique(6.2, 6.4, 6.6, 6.8, 7.0);

        service.ingest(message(DEVICE, 7.0), "topic");

        Alert alert = alerteEnregistree();
        assertThat(alert.getType()).isEqualTo("TEMPERATURE_TREND");
        assertThat(alert.getSeverity()).isEqualTo("WARNING");
        assertThat(alert.getMessage()).contains("~5 min");
    }

    @Test
    void nAlertePasQuandLaTemperatureEstStable() {
        historique(5.0, 5.0, 5.0, 5.0, 5.0);

        service.ingest(message(DEVICE, 5.0), "topic");

        verify(alertRepository, never()).save(any());
    }

    @Test
    void attendCinqRelevesAvantDeCalculerUneTendance() {
        historique(6.4, 6.6, 6.8, 7.0);

        service.ingest(message(DEVICE, 7.0), "topic");

        verify(alertRepository, never()).save(any());
    }

    @Test
    void clotLAlerteDeTendanceQuandLaTemperatureRedescend() {
        Alert tendance = new Alert();
        tendance.setType("TEMPERATURE_TREND");
        lenient().when(alertRepository.findTopByDeviceIdAndTypeAndResolvedFalseOrderByCreatedAtDesc(DEVICE, "TEMPERATURE_TREND"))
                .thenReturn(Optional.of(tendance));
        historique(7.0, 6.8, 6.6, 6.4, 6.2);

        service.ingest(message(DEVICE, 6.2), "topic");

        assertThat(tendance.isResolved()).isTrue();
        assertThat(tendance.getStatus()).isEqualTo(AlertStatus.RESOLVED);
        assertThat(tendance.getResolvedAt()).isNotNull();
    }

    @Test
    void enregistreUnRefrigerateurInconnuAvecLaPlageParDefaut() {
        lenient().when(refrigeratorRepository.findByDeviceId("FRIDGE-999")).thenReturn(Optional.empty());

        service.ingest(message("FRIDGE-999", 5.0), "topic");

        ArgumentCaptor<Refrigerator> captor = ArgumentCaptor.forClass(Refrigerator.class);
        verify(refrigeratorRepository, atLeastOnce()).save(captor.capture());
        Refrigerator cree = captor.getValue();
        assertThat(cree.getDeviceId()).isEqualTo("FRIDGE-999");
        assertThat(cree.getMinTemperature()).isEqualTo(2.0);
        assertThat(cree.getMaxTemperature()).isEqualTo(8.0);
    }

    private Alert alerteEnregistree() {
        ArgumentCaptor<Alert> captor = ArgumentCaptor.forClass(Alert.class);
        verify(alertRepository).save(captor.capture());
        return captor.getValue();
    }

    /** Un releve par minute, du plus ancien au plus recent ; le depot les rend dans l'ordre inverse. */
    private void historique(double... temperatures) {
        List<SensorReading> readings = new ArrayList<>();
        for (int i = 0; i < temperatures.length; i++) {
            SensorReading reading = new SensorReading();
            reading.setDeviceId(DEVICE);
            reading.setTemperature(temperatures[i]);
            reading.setRecordedAt(T0.plusSeconds(60L * i));
            readings.add(0, reading);
        }
        lenient().when(readingRepository.findByDeviceIdOrderByRecordedAtDesc(eq(DEVICE), any())).thenReturn(readings);
    }

    private static TelemetryMessage message(String deviceId, double temperature) {
        TelemetryMessage message = new TelemetryMessage();
        message.setDeviceId(deviceId);
        message.setTemperature(temperature);
        message.setHumidity(50.0);
        message.setTimestamp(T0.toString());
        return message;
    }
}
