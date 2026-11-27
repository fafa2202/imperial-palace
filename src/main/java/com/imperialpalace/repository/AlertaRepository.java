package com.imperialpalace.repository;

import com.imperialpalace.model.Alerta;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
public interface AlertaRepository extends JpaRepository<Alerta, Long> {
    List<Alerta> findByParaOrderByQuandoDesc(String para);
}
