package com.micultura.backend;

import com.micultura.backend.config.DataSeeder;
import com.micultura.backend.entity.Evento;
import com.micultura.backend.entity.SavedEvent;
import com.micultura.backend.entity.User;
import com.micultura.backend.repository.EventoRepository;
import com.micultura.backend.repository.SavedEventRepository;
import com.micultura.backend.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class DataSeederTests {

    @Autowired DataSeeder seeder;
    @Autowired EventoRepository eventos;
    @Autowired SavedEventRepository savedEvents;
    @Autowired UserRepository users;

    @Test
    void reseedingKeepsExistingAndSavedEvents() {
        List<Evento> old = eventos.findAll();
        assertThat(old).isNotEmpty();
        old.forEach(e -> e.setFecha(LocalDate.now().minusDays(1)));
        eventos.saveAllAndFlush(old);
        User user = users.save(User.builder().nombre("A").email("seed@example.com").passwordHash("x").build());
        SavedEvent saved = savedEvents.saveAndFlush(
                SavedEvent.builder().user(user).evento(old.get(0)).build());

        seeder.run();

        assertThat(savedEvents.existsById(saved.getId())).isTrue();
        assertThat(eventos.findAll()).containsAll(old);
        long upcoming = eventos.countByFechaGreaterThanEqual(LocalDate.now());
        assertThat(upcoming).isPositive();
        assertThat(eventos.count()).isEqualTo(old.size() + upcoming);

        seeder.run();
        assertThat(eventos.count()).isEqualTo(old.size() + upcoming);
    }
}
