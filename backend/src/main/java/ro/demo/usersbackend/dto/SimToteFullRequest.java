package ro.demo.usersbackend.dto;

// Tote Full: in tote-ul tinta mai incap doar pieces bucati din ce trebuie mutat
public record SimToteFullRequest(Integer station, String sourceTote, String targetTote, Integer pieces) {
}
