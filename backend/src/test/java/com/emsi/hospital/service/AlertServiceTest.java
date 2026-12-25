package com.emsi.hospital.service;

import com.emsi.hospital.dto.AlertResponse;
import com.emsi.hospital.model.Alert;
import com.emsi.hospital.repository.AlertRepository;
import com.emsi.hospital.repository.AppUserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.messaging.simp.SimpMessagingTemplate;

import java.util.List;
import java.util.NoSuchElementException;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AlertServiceTest {

    @Mock
    private AlertRepository alertRepository;
    @Mock
    private AppUserRepository userRepository;
    @Mock
    private SimpMessagingTemplate messagingTemplate;
    @InjectMocks
    private AlertService service;

    @Test
    void demarreUneIntervention() {
        Alert alert = new Alert();
        when(alertRepository.findById(1L)).thenReturn(Optional.of(alert));
        when(alertRepository.save(alert)).thenReturn(alert);

        AlertResponse response = service.startIntervention(1L, null);

        assertThat(response.status()).isEqualTo("IN_PROGRESS");
        assertThat(response.assignedAt()).isNotNull();
        assertThat(response.resolved()).isFalse();
        verify(messagingTemplate).convertAndSend("/topic/alerts", response);
    }

    @Test
    void clotUneAlerteAvecSaNote() {
        Alert alert = new Alert();
        when(alertRepository.findById(1L)).thenReturn(Optional.of(alert));
        when(alertRepository.save(alert)).thenReturn(alert);

        AlertResponse response = service.resolve(1L, null, "Porte refermee");

        assertThat(response.status()).isEqualTo("RESOLVED");
        assertThat(response.resolved()).isTrue();
        assertThat(response.resolvedAt()).isNotNull();
        assertThat(response.resolutionNote()).isEqualTo("Porte refermee");
        verify(messagingTemplate).convertAndSend("/topic/alerts", response);
    }

    @Test
    void refuseUneAlerteInexistante() {
        when(alertRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.resolve(99L, null, null)).isInstanceOf(NoSuchElementException.class);
        verifyNoInteractions(messagingTemplate);
    }

    @Test
    void neRenvoieRienSansRefrigerateurAssigne() {
        assertThat(service.getAlertsForDevices(null, List.of())).isEmpty();
        verifyNoInteractions(alertRepository);
    }
}
