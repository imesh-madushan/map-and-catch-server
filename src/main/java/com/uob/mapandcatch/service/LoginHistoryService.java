package com.uob.mapandcatch.service;

import com.uob.mapandcatch.client.geo.Location;
import com.uob.mapandcatch.dto.ApiDtos;
import com.uob.mapandcatch.entity.LoginRecord;
import com.uob.mapandcatch.repository.LoginRecordRepository;
import com.uob.mapandcatch.repository.PlayerRepository;

import lombok.RequiredArgsConstructor;

import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;

/** Keeps the latest sign ins of each player. Older ones are removed, so the table never grows without limit. */
@Service
@RequiredArgsConstructor
public class LoginHistoryService {
    static final int KEEP = 10;

    private final LoginRecordRepository records;
    private final PlayerRepository players;

    @Transactional
    public void record(long playerId, String ip, Location location, String device, Instant at) {
        records.save(new LoginRecord(
                players.getReferenceById(playerId),
                ip,
                location.countryCode(),
                location.country(),
                location.city(),
                location.latitude(),
                location.longitude(),
                device,
                at));

        List<Long> newest = records.findByPlayer_IdOrderByLoggedInAtDescIdDesc(playerId, PageRequest.of(0, KEEP)).stream()
                .map(LoginRecord::getId)
                .toList();
        records.deleteAllExcept(playerId, newest);
    }

    @Transactional(readOnly = true)
    public List<ApiDtos.SignIn> latest(long playerId) {
        return records.findByPlayer_IdOrderByLoggedInAtDescIdDesc(playerId, PageRequest.of(0, KEEP)).stream()
                .map(record -> toView(record))
                .toList();
    }

    static ApiDtos.SignIn toView(LoginRecord record) {
        Location location = new Location(
                record.getCountryCode(), record.getCountry(), record.getCity(), "", record.getLatitude(), record.getLongitude());
        return ApiDtos.SignIn.of(record.getIp(), location, record.getDevice(), record.getLoggedInAt());
    }
}
