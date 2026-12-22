package com.alooa.swish.service;

import com.alooa.swish.dto.request.UpdateShotsRequest;
import com.alooa.swish.dto.response.ShotsResponse;
import com.alooa.swish.dto.request.CreateShotsRequest;

import java.util.List;

public interface ShotsService {
    public List<ShotsResponse> findAll();
    public ShotsResponse findById(Long id);
    public ShotsResponse createShots(CreateShotsRequest request);
    public void deleteById(Long id);
   public ShotsResponse updateShots(Long id, UpdateShotsRequest request);
}
