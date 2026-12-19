package com.example.jaehaeieum.disaster;

import java.util.List;

import org.springframework.data.domain.Sort;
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
        // 신고 화면과 테스트가 첫 번째 사건(우박)을 기준으로 쓰므로 등록 순서를 지킨다.
        return repository.findAll(Sort.by("id"));
    }
}
