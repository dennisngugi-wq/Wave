package ddd.wave.entity;

import jakarta.persistence.*;

@Entity
public class TargetLevel {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(unique = true)
    private String levelName; // e.g. VERY_HIGH, HIGH, MEDIUM, LOW, VERY_LOW

    private int target;

    // Getters and setters
    public Long getId() { return id; }
    public String getLevelName() { return levelName; }
    public void setLevelName(String levelName) { this.levelName = levelName; }
    public int getTarget() { return target; }
    public void setTarget(int target) { this.target = target; }
}
