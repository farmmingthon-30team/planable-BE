package kr.planable.api.meta;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import kr.planable.api.meta.MetaResponses.GlossaryItem;

@Entity
@Table(name = "glossary_terms")
public class GlossaryTermEntity {

    @Id
    @Column(length = 50)
    private String term;

    @Column(name = "plain_text", nullable = false, length = 300)
    private String plainText;

    @Column(name = "sign_video_url", length = 500)
    private String signVideoUrl;

    @Column(name = "source_id", length = 40)
    private String sourceId;

    protected GlossaryTermEntity() {
    }

    public GlossaryItem toItem() {
        return new GlossaryItem(term, plainText, signVideoUrl, sourceId);
    }
}
