import re
from collections import Counter
from fastapi import FastAPI
from pydantic import BaseModel
import spacy

app = FastAPI(title="SecureDoc NLP Sensitivity & Keyword Engine")
nlp = spacy.load("en_core_web_sm")

SENSITIVE_KEYWORDS = {"confidential", "secret", "password", "salary", "ssn", "aadhaar", "pan", "proprietary", "restricted"}

class TextPayload(BaseModel):
    text: str

@app.post("/analyze")
def analyze_document(payload: TextPayload):
    text = payload.text.strip()
    if not text:
        return {"sensitivityLevel": "PUBLIC", "keywords": [], "entities": []}

    doc = nlp(text)

    # 1. Named Entity Recognition (NER)
    sensitive_labels = {"PERSON", "ORG", "MONEY", "CARDINAL"}
    detected_entities = [
        f"{ent.text} ({ent.label_})"
        for ent in doc.ents if ent.label_ in sensitive_labels
    ]

    # 2. Regex PII Detection (Emails & Phone Numbers)
    emails = re.findall(r"[a-zA-Z0-9_.+-]+@[a-zA-Z0-9-]+\.[a-zA-Z0-9-.]+", text)
    phones = re.findall(r"\b\d{10}\b", text)
    if emails:
        detected_entities.append(f"EMAIL_COUNT:{len(emails)}")
    if phones:
        detected_entities.append(f"PHONE_COUNT:{len(phones)}")

    # 3. Keyword Extraction (Lemmatized nouns & proper nouns without stopwords)
    tokens = [
        token.lemma_.lower()
        for token in doc
        if not token.is_stop and not token.is_punct and token.pos_ in {"NOUN", "PROPN"} and len(token.text) > 2
    ]
    top_keywords = [word for word, _ in Counter(tokens).most_common(5)]

    # 4. Sensitivity Classification Logic
    lower_text = text.lower()
    has_restricted_word = any(word in lower_text for word in SENSITIVE_KEYWORDS)

    if has_restricted_word or len(emails) > 0 or len(phones) > 0 or len(detected_entities) >= 3:
        sensitivity = "CONFIDENTIAL"
    elif len(detected_entities) > 0:
        sensitivity = "INTERNAL"
    else:
        sensitivity = "PUBLIC"

    return {
        "sensitivityLevel": sensitivity,
        "keywords": top_keywords,
        "entities": list(set(detected_entities))
    }