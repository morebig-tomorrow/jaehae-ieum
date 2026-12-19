package com.example.jaehaeieum.disaster;

import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.example.jaehaeieum.global.ApiException;

@Service
@Transactional(readOnly = true)
public class DisasterEventService {

    private final DisasterEventRepository repository;

    public DisasterEventService(DisasterEventRepository repository) {
        this.repository = repository;
    }

    public DisasterEvent get(Long id) {
        return repository.findById(id).orElseThrow(() -> ApiException.notFound("재해 사건", id));
    }

    public List<DisasterEvent> findAll() {
        return repository.findAll();
    }
}
