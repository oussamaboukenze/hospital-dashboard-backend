package com.emsi.hospital.service;

import com.emsi.hospital.dto.TelemetryMessage;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.eclipse.paho.client.mqttv3.MqttMessage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

@ExtendWith(MockitoExtension.class)
class MqttSubscriberTest {

    @Mock
    private TelemetryService telemetryService;

    private MqttSubscriber subscriber;

    @BeforeEach
    void setUp() {
        // connect() n'est pas appele : aucun broker n'est necessaire.
        subscriber = new MqttSubscriber(telemetryService, new ObjectMapper(),
                "tcp://localhost:1883", "test", "", "", "test/topic", 1, 1);
    }

    @Test
    void transmetUnReleveValide() {
        recevoir("{\"deviceId\":\"FRIDGE-001\",\"temperature\":4.5,\"humidity\":50}");

        ArgumentCaptor<TelemetryMessage> captor = ArgumentCaptor.forClass(TelemetryMessage.class);
        verify(telemetryService).ingest(captor.capture(), eq("test/topic"));
        assertThat(captor.getValue().getDeviceId()).isEqualTo("FRIDGE-001");
        assertThat(captor.getValue().getTemperature()).isEqualTo(4.5);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "pas du json",
            "{\"temperature\":4.5}",
            "{\"deviceId\":\"FRIDGE-001\"}"
    })
    void ignoreUnMessageInvalide(String payload) {
        recevoir(payload);

        verifyNoInteractions(telemetryService);
    }

    private void recevoir(String payload) {
        subscriber.messageArrived("test/topic", new MqttMessage(payload.getBytes(StandardCharsets.UTF_8)));
    }
}
