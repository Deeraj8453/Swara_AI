import logging
import re
import uuid
from dataclasses import dataclass
from datetime import datetime, timedelta, timezone
from typing import Any, Optional
from zoneinfo import ZoneInfo

from sqlalchemy import or_
from sqlalchemy.ext.asyncio import AsyncSession
from sqlalchemy.future import select

from src.ai.memory_extractor import _contains_sensitive_secret
from src.ai.memory_manager import MemoryManager
from src.core.config import settings
from src.models.productivity import Note, Reminder, Todo
from src.models.user import User

logger = logging.getLogger("swara.ai.intent_engine")

_NATIVE_DIGITS = str.maketrans("०१२३४५६७८९೦೧೨೩೪೫೬೭೮೯", "01234567890123456789")

_NUMBER_WORDS = {
    # English
    "one": 1, "two": 2, "three": 3, "four": 4, "five": 5, "six": 6,
    "seven": 7, "eight": 8, "nine": 9, "ten": 10, "eleven": 11, "twelve": 12,
    "fifteen": 15, "twenty": 20, "thirty": 30, "forty five": 45, "half": 30,
    # Hindi
    "एक": 1, "दो": 2, "तीन": 3, "चार": 4, "पांच": 5, "पाँच": 5, "छह": 6, "छः": 6,
    "सात": 7, "आठ": 8, "नौ": 9, "दस": 10, "ग्यारह": 11, "बारह": 12,
    "पंद्रह": 15, "बीस": 20, "तीस": 30, "आधा": 30,
    # Kannada
    "ಒಂದು": 1, "ಎರಡು": 2, "ಮೂರು": 3, "ನಾಲ್ಕು": 4, "ಐದು": 5, "ಆರು": 6,
    "ಏಳು": 7, "ಎಂಟು": 8, "ಒಂಬತ್ತು": 9, "ಹತ್ತು": 10, "ಹನ್ನೊಂದು": 11, "ಹನ್ನೆರಡು": 12,
    "ಹದಿನೈದು": 15, "ಇಪ್ಪತ್ತು": 20, "ಮೂವತ್ತು": 30, "ಅರ್ಧ": 30,
}

_RESPONSES = {
    "need_reminder_time": {
        "en": "When should I remind you? Please say a time like tomorrow at 10 AM or in 30 minutes.",
        "hi": "मैं आपको कब याद दिलाऊँ? कृपया समय बताएं, जैसे कल सुबह 10 बजे या 30 मिनट में।",
        "kn": "ನಾನು ನಿಮಗೆ ಯಾವಾಗ ನೆನಪಿಸಲಿ? ದಯವಿಟ್ಟು ಸಮಯವನ್ನು ತಿಳಿಸಿ, ಉದಾಹರಣೆಗೆ ನಾಳೆ ಬೆಳಿಗ್ಗೆ 10 ಗಂಟೆಗೆ ಅಥವಾ 30 ನಿಮಿಷದಲ್ಲಿ.",
        "ta": "எப்போது நினைவூட்ட வேண்டும்? நாளை காலை 10 மணி அல்லது 30 நிமிடங்களில் என்று சொல்லுங்கள்.",
        "te": "నేను మీకు ఎప్పుడు గుర్తు చేయాలి? దయచేసి సమయం చెప్పండి, ఉదాహరణకు రేపు ఉదయం 10 గంటలకు.",
        "ml": "എപ്പോൾ ഓർമ്മിപ്പിക്കണം? നാളെ രാവിലെ 10 മണി അല്ലെങ്കിൽ 30 മിനിറ്റിനുള്ളിൽ എന്ന് പറയൂ.",
    },
    "need_note_content": {
        "en": "What would you like me to save in your note?",
        "hi": "आप नोट में क्या सेव करना चाहते हैं? कृपया बताएं।",
        "kn": "ನೋಟ್‌ನಲ್ಲಿ ಏನನ್ನು ಸೇವ್ ಮಾಡಬೇಕು ಎಂದು ಹೇಳಿ.",
        "ta": "குறிப்பில் என்ன சேமிக்க வேண்டும் என்று சொல்லுங்கள்.",
        "te": "నోట్‌లో ఏమి సేవ్ చేయాలో చెప్పండి.",
        "ml": "കുറിപ്പിൽ എന്താണ് സേവ് ചെയ്യേണ്ടതെന്ന് പറയൂ.",
    },
    "need_task_title": {
        "en": "What task should I add to your list?",
        "hi": "मैं आपकी सूची में कौन सा काम जोड़ूँ?",
        "kn": "ನಿಮ್ಮ ಪಟ್ಟಿಗೆ ಯಾವ ಕೆಲಸವನ್ನು ಸೇರಿಸಲಿ?",
        "ta": "உங்கள் பட்டியலில் எந்தப் பணியைச் சேர்க்க வேண்டும்?",
        "te": "మీ జాబితాలో ఏ పనిని జోడించాలి?",
        "ml": "നിങ്ങളുടെ പട്ടികയിൽ ഏത് ടാസ്‌ക് ചേർക്കണം?",
    },
    "need_memory_fact": {
        "en": "What would you like me to remember?",
        "hi": "आप मुझे क्या याद रखने के लिए कहना चाहते हैं?",
        "kn": "ನಾನು ಏನನ್ನು ನೆನಪಿಟ್ಟುಕೊಳ್ಳಬೇಕು?",
        "ta": "நான் எதை நினைவில் வைத்துக்கொள்ள வேண்டும்?",
        "te": "నేను ఏమి గుర్తుంచుకోవాలి?",
        "ml": "ഞാൻ എന്താണ് ഓർത്തിരിക്കേണ്ടത്?",
    },
    "secret_blocked": {
        "en": "For your privacy, I do not store passwords, PINs, OTPs, card numbers, or ID numbers in memory.",
        "hi": "आपकी गोपनीयता के लिए, मैं पासवर्ड, पिन, ओटीपी, कार्ड नंबर या पहचान पत्र नंबर मेमोरी में सेव नहीं करती हूँ।",
        "kn": "ನಿಮ್ಮ ಗೌಪ್ಯತೆಗಾಗಿ, ಪಾಸ್‌ವರ್ಡ್, ಪಿನ್, ಓಟಿಪಿ, ಕಾರ್ಡ್ ಸಂಖ್ಯೆ ಅಥವಾ ಗುರುತಿನ ಸಂಖ್ಯೆಯನ್ನು ನಾನು ಸೇವ್ ಮಾಡುವುದಿಲ್ಲ.",
        "ta": "உங்கள் தனியுரிமைக்காக, கடவுச்சொற்கள், PIN, OTP அல்லது அட்டை எண்களை நான் சேமிப்பதில்லை.",
        "te": "మీ గోప్యత కోసం, పాస్‌వర్డ్‌లు, PINలు, OTPలు లేదా కార్డు నంబర్లను నేను సేవ్ చేయను.",
        "ml": "നിങ്ങളുടെ സ്വകാര്യതയ്ക്കായി, പാസ്‌വേഡുകൾ, PIN, OTP, കാർഡ് നമ്പറുകൾ എന്നിവ ഞാൻ സൂക്ഷിക്കുന്നില്ല.",
    },
    "help": {
        "en": (
            "You can speak to me in Kannada, Hindi, Tamil, Telugu, Malayalam, or English—including mixed speech like Kanglish or Hinglish. "
            "Ask me to set or change reminders, save or search notes, manage tasks, translate phrases, remember preferences, check time, or calculate numbers."
        ),
        "hi": (
            "आप मुझसे हिंदी, कन्नड़, तमिल, तेलुगु, मलयालम या अंग्रेज़ी में बात कर सकते हैं। "
            "मैं आपके रिमाइंडर सेट/बदल सकती हूँ, नोट्स सेव और खोज सकती हूँ, काम बता सकती हूँ, "
            "वाक्यों का अनुवाद कर सकती हूँ, जरूरी बातें याद रख सकती हूँ और समय या हिसाब बता सकती हूँ।"
        ),
        "kn": (
            "ನೀವು ನನ್ನೊಂದಿಗೆ ಕನ್ನಡ, ಹಿಂದಿ, ತಮಿಳು, ತೆಲುಗು, ಮಲಯಾಳಂ ಅಥವಾ ಇಂಗ್ಲಿಷ್‌ನಲ್ಲಿ (ಕಂಗ್ಲಿಷ್ ಸೇರಿದಂತೆ) ಮಾತನಾಡಬಹುದು. "
            "ರಿಮೈಂಡರ್ ಸೆಟ್/ಬದಲಾಯಿಸಲು, ನೋಟ್ಸ್ ಸೇವ್ ಮಾಡಲು, ಕೆಲಸಗಳನ್ನು ಕೇಳಲು, ಅನುವಾದ ಮಾಡಲು ಮತ್ತು ಲೆಕ್ಕ ಕೇಳಲು ನನ್ನನ್ನು ಬಳಸಬಹುದು."
        ),
        "ta": (
            "நீங்கள் என்னிடம் தமிழ், கன்னடம், இந்தி, தெலுங்கு, மலையாளம் அல்லது ஆங்கிலத்தில் பேசலாம். "
            "நினைவூட்டல்கள் அமைக்க/மாற்ற, குறிப்புகள் சேமிக்க, பணிகள் பார்க்க மற்றும் மொழிபெயர்க்க உதவுவேன்."
        ),
        "te": (
            "మీరు నాతో తెలుగు, కన్నడ, హిందీ, తమిళం, మలయాళం లేదా ఇంగ్లీష్‌లో మాట్లాడవచ్చు. "
            "రిమైండర్లు, నోట్స్, పనులు మరియు అనువాదాలలో నేను సహాయం చేస్తాను."
        ),
        "ml": (
            "നിങ്ങൾക്ക് എന്നോട് മലയാളം, കന്നഡ, ഹിന്ദി, തമിഴ്, തെലുങ്ക് അല്ലെങ്കിൽ ഇംഗ്ലീഷിൽ സംസാരിക്കാം. "
            "ഓർമ്മപ്പെടുത്തലുകൾ, കുറിപ്പുകൾ, ടാസ്ക്കുകൾ, വിവർത്തനങ്ങൾ എന്നിവയിൽ ഞാൻ സഹായിക്കാം."
        ),
    },
    "no_notes": {
        "en": "You don't have any saved notes yet.",
        "hi": "आपके पास अभी कोई सेव किया हुआ नोट नहीं है।",
        "kn": "ನಿಮ್ಮ ಬಳಿ ಇನ್ನೂ ಯಾವುದೇ ನೋಟ್ಸ್ ಸೇವ್ ಆಗಿಲ್ಲ.",
        "ta": "உங்களிடம் சேமித்த குறிப்புகள் எதுவும் இல்லை.",
        "te": "మీ వద్ద ఇంకా సేవ్ చేసిన నోట్స్ లేవు.",
        "ml": "നിങ്ങളുടെ പക്കൽ സേവ് ചെയ്ത കുറിപ്പുകൾ ഒന്നുമില്ല.",
    },
    "no_tasks": {
        "en": "You have no pending tasks right now.",
        "hi": "अभी आपका कोई काम बाकी नहीं है।",
        "kn": "ಸದ್ಯಕ್ಕೆ ನಿಮ್ಮ ಬಳಿ ಯಾವುದೇ ಬಾಕಿ ಕೆಲಸಗಳಿಲ್ಲ.",
        "ta": "தற்போது நிலுவையில் பணிகள் எதுவும் இல்லை.",
        "te": "ప్రస్తుతం మీకు పెండింగ్ పనులు ఏవీ లేవు.",
        "ml": "നിലവിൽ ബാക്കിയുള്ള ടാസ്ക്കുകളൊന്നുമില്ല.",
    },
    "no_reminders": {
        "en": "You don't have any upcoming reminders.",
        "hi": "आपका कोई आने वाला रिमाइंडर नहीं है।",
        "kn": "ನಿಮ್ಮ ಬಳಿ ಮುಂದಿನ ಯಾವುದೇ ರಿಮೈಂಡರ್‌ಗಳಿಲ್ಲ.",
        "ta": "உங்களுக்கு வரவிருக்கும் நினைவூட்டல்கள் எதுவும் இல்லை.",
        "te": "మీకు రాబోయే రిమైండర్లు ఏవీ లేవు.",
        "ml": "വരാനിരിക്കുന്ന ഓർമ്മപ്പെടുത്തലുകൾ ഒന്നുമില്ല.",
    },
    "no_memories": {
        "en": "I haven't saved any personal memories for you yet. You can tell me something to remember anytime.",
        "hi": "मैंने अभी आपके बारे में कोई व्यक्तिगत जानकारी सेव नहीं की है।",
        "kn": "ನಾನು ಇನ್ನೂ ನಿಮ್ಮ ಬಗ್ಗೆ ಯಾವುದೇ ವೈಯಕ್ತಿಕ ಮಾಹಿತಿಯನ್ನು ಸೇವ್ ಮಾಡಿಲ್ಲ.",
        "ta": "உங்களைப் பற்றிய தனிப்பட்ட தகவல்கள் எதுவும் இன்னும் சேமிக்கப்படவில்லை.",
        "te": "మీ గురించి వ్యక్తిగత జ్ఞాపకాలు ఇంకా సేవ్ చేయబడలేదు.",
        "ml": "നിങ്ങളെക്കുറിച്ചുള്ള വ്യക്തിഗത വിവരങ്ങളൊന്നും ഇതുവരെ സേവ് ചെയ്തിട്ടില്ല.",
    },
    "default_reminder_title": {
        "en": "Reminder",
        "hi": "रिमाइंडर",
        "kn": "ನೆನಪಿಸುವಿಕೆ",
        "ta": "நினைவூட்டல்",
        "te": "రిమైండర్",
        "ml": "ഓർമ്മപ്പെടുത്തൽ",
    },
}

_LANG_TARGET_ALIASES = {
    "english": "en", "angrezi": "en", "अंग्रेज़ी": "en", "ಇಂಗ್ಲಿಷ್": "en",
    "hindi": "hi", "हिन्दी": "hi", "हिंदी": "hi", "ಹಿಂದಿ": "hi",
    "kannada": "kn", "ಕನ್ನಡ": "kn", "कन्नड़": "kn", "कन्नड": "kn",
    "tamil": "ta", "தமிழ்": "ta", "तमिल": "ta", "ತಮಿಳು": "ta",
    "telugu": "te", "తెలుగు": "te", "तेलुगु": "te", "ತೆಲುಗು": "te",
    "malayalam": "ml", "മലയാളം": "ml", "मलयालम": "ml", "ಮಲಯಾಳಂ": "ml",
}

_LANG_DISPLAY_NAME = {
    "en": "English",
    "hi": "Hindi",
    "kn": "Kannada",
    "ta": "Tamil",
    "te": "Telugu",
    "ml": "Malayalam",
}

# Offline phrasebook covering everyday speech across all 6 Round 1 languages
_PHRASEBOOK: dict[str, dict[str, str]] = {
    "good morning": {
        "en": "Good morning",
        "hi": "सुप्रभात (Suprabhat)",
        "kn": "ಶುಭೋದಯ (Shubhodaya)",
        "ta": "காலை வணக்கம் (Kaalai vanakkam)",
        "te": "శుభోదయం (Shubhodayam)",
        "ml": "സുപ്രഭാതം (Suprabhatham)",
    },
    "good afternoon": {
        "en": "Good afternoon",
        "hi": "नमस्कार (Namaskar)",
        "kn": "ಶುಭ ಮಧ್ಯಾಹ್ನ (Shubha madhyahna)",
        "ta": "மதிய வணக்கம் (Mathiya vanakkam)",
        "te": "శుభ మధ్యాహ్నం (Shubha madhyahnam)",
        "ml": "ശുഭ ഉച്ച (Shubha uchcha)",
    },
    "good evening": {
        "en": "Good evening",
        "hi": "शुभ संध्या (Shubh sandhya)",
        "kn": "ಶುಭ ಸಂಜೆ (Shubha sanje)",
        "ta": "மாலை வணக்கம் (Maalai vanakkam)",
        "te": "శుభ సాయంత్రం (Shubha sayantram)",
        "ml": "ശുഭ സായാഹ്നം (Shubha sayahnam)",
    },
    "good night": {
        "en": "Good night",
        "hi": "शुभ रात्रि (Shubh ratri)",
        "kn": "ಶುಭ ರಾತ್ರಿ (Shubha ratri)",
        "ta": "இனிய இரவு (Iniya iravu)",
        "te": "శుభ రాత్రి (Shubha ratri)",
        "ml": "ശുഭ രാത്രി (Shubha rathri)",
    },
    "hello": {
        "en": "Hello",
        "hi": "नमस्ते (Namaste)",
        "kn": "ನಮಸ್ಕಾರ (Namaskara)",
        "ta": "வணக்கம் (Vanakkam)",
        "te": "నమస్కారం (Namaskaram)",
        "ml": "നമസ്കാരം (Namaskaram)",
    },
    "thank you": {
        "en": "Thank you",
        "hi": "धन्यवाद (Dhanyawad)",
        "kn": "ಧನ್ಯವಾದಗಳು (Dhanyavadagalu)",
        "ta": "நன்றி (Nandri)",
        "te": "ధన్యవాదాలు (Dhanyavadalu)",
        "ml": "നന്ദി (Nanni)",
    },
    "thanks": {
        "en": "Thank you",
        "hi": "धन्यवाद (Dhanyawad)",
        "kn": "ಧನ್ಯವಾದ (Dhanyavada)",
        "ta": "நன்றி (Nandri)",
        "te": "ధన్యవాదాలు (Dhanyavadalu)",
        "ml": "നന്ദി (Nanni)",
    },
    "please": {
        "en": "Please",
        "hi": "कृपया (Kripaya)",
        "kn": "ದಯವಿಟ್ಟು (Dayavittu)",
        "ta": "தயவுசெய்து (Thayavu seydhu)",
        "te": "దయచేసి (Dayachesi)",
        "ml": "ദയവായി (Dayavayi)",
    },
    "sorry": {
        "en": "Sorry",
        "hi": "माफ़ कीजिए (Maaf kijiye)",
        "kn": "ಕ್ಷಮಿಸಿ (Kshamisi)",
        "ta": "மன்னிக்கவும் (Mannikkavum)",
        "te": "క్షమించండి (Kshaminchandi)",
        "ml": "ക്ഷമിക്കണം (Kshamikkanam)",
    },
    "how are you": {
        "en": "How are you?",
        "hi": "आप कैसे हैं? (Aap kaise hain?)",
        "kn": "ನೀವು ಹೇಗಿದ್ದೀರಿ? (Neevu hegiddiri?)",
        "ta": "நீங்கள் எப்படி இருக்கிறீர்கள்? (Neengal eppadi irukkireergal?)",
        "te": "మీరు ఎలా ఉన్నారు? (Meeru ela unnaru?)",
        "ml": "സുഖമാണോ? (Sughamano?)",
    },
    "yes": {
        "en": "Yes",
        "hi": "हाँ (Haan)",
        "kn": "ಹೌದು (Haudu)",
        "ta": "ஆம் (Aam)",
        "te": "అవును (Avunu)",
        "ml": "അതെ (Athe)",
    },
    "no": {
        "en": "No",
        "hi": "नहीं (Nahin)",
        "kn": "ಇಲ್ಲ (Illa)",
        "ta": "இல்லை (Illai)",
        "te": "కాదు (Kaadu)",
        "ml": "ഇല്ല (Illa)",
    },
    "help": {
        "en": "Help",
        "hi": "मदद (Madad)",
        "kn": "ಸಹಾಯ (Sahaya)",
        "ta": "உதவி (Udhavi)",
        "te": "సహాయం (Sahayam)",
        "ml": "സഹായം (Sahayam)",
    },
    "water": {
        "en": "Water",
        "hi": "पानी (Paani)",
        "kn": "ನೀರು (Neeru)",
        "ta": "தண்ணீர் (Thanneer)",
        "te": "నీళ్ళు (Neellu)",
        "ml": "വെള്ളം (Vellam)",
    },
    "medicine": {
        "en": "Medicine",
        "hi": "दवाई (Dawai)",
        "kn": "ಔಷಧಿ (Aushadhi)",
        "ta": "மருந்து (Marundhu)",
        "te": "మందులు (Mandulu)",
        "ml": "മരുന്ന് (Marunnu)",
    },
    "electricity bill": {
        "en": "Electricity bill",
        "hi": "बिजली का बिल (Bijli ka bill)",
        "kn": "ವಿದ್ಯುತ್ ಬಿಲ್ (Vidyut bill)",
        "ta": "மின்சார கட்டணம் (Minsaara kattanam)",
        "te": "కరెంట్ బిల్లు (Current billu)",
        "ml": "വൈദ്യുതി ബിൽ (Vaidyuthi bill)",
    },
    "tomorrow": {
        "en": "Tomorrow",
        "hi": "कल (Kal)",
        "kn": "ನಾಳೆ (Naale)",
        "ta": "நாளை (Naalai)",
        "te": "రేపు (Repu)",
        "ml": "നാളെ (Naale)",
    },
    "today": {
        "en": "Today",
        "hi": "आज (Aaj)",
        "kn": "ಇಂದು (Indu)",
        "ta": "இன்று (Indru)",
        "te": "ఈ రోజు (Ee roju)",
        "ml": "ഇന്ന് (Innu)",
    },
    "how much": {
        "en": "How much?",
        "hi": "कितना? (Kitna?)",
        "kn": "ಎಷ್ಟು? (Eshtu?)",
        "ta": "எவ்வளவு? (Evvalavu?)",
        "te": "ఎంత? (Entha?)",
        "ml": "എത്ര? (Ethra?)",
    },
}

def _loc(mapping: dict[str, str], lang: str) -> str:
    return mapping.get(lang) or mapping["en"]


def _has_explicit_day_hint(lowered: str) -> bool:
    day_terms = [
        "day after tomorrow", "ನಾಡಿದ್ದು", "परसों", "naadiddu", "parso", "ellundi",
        "tomorrow", "ನಾಳೆ", "कल", "naale", "naalai", "repu", "kal",
        "today", "ಇಂದು", "ಇವತ್ತು", "आज", "tonight", "ivattu", "indru", "eeroju", "innu", "aaj",
    ]
    return any(re.search(rf"(?<!\w){re.escape(term)}(?!\w)", lowered) for term in day_terms)


@dataclass
class IntentResult:
    handled: bool
    intent: str
    reply_text: str
    language: str
    action_payload: Optional[dict[str, Any]] = None


def _normalize_digits(text: str) -> str:
    return (text or "").translate(_NATIVE_DIGITS)


def _get_zone(tz_name: Optional[str]):
    target = tz_name or "Asia/Kolkata"
    try:
        return ZoneInfo(target)
    except Exception:
        if target in ("Asia/Kolkata", "Asia/Calcutta", "IST"):
            return timezone(timedelta(hours=5, minutes=30), name="IST")
        try:
            return ZoneInfo("Asia/Kolkata")
        except Exception:
            return timezone.utc


def _extract_number(fragment: str) -> Optional[int]:
    normalized = _normalize_digits(fragment)
    digit_match = re.search(r"\b(\d{1,2})\b", normalized)
    if digit_match:
        return int(digit_match.group(1))
    lowered = normalized.lower()
    for word, val in _NUMBER_WORDS.items():
        if re.search(rf"(?<!\w){re.escape(word)}(?!\w)", lowered):
            return val
    return None


def parse_reminder_datetime(text: str, tz_name: str = "Asia/Kolkata", now: Optional[datetime] = None) -> Optional[datetime]:
    """
    Timezone-aware parser for multilingual & code-switched (English/Hindi/Kannada/Tamil/Telugu/Malayalam)
    date and time expressions. Returns a timezone-aware UTC datetime or None if absent.
    """
    tz = _get_zone(tz_name)
    local_now = (now or datetime.now(timezone.utc)).astimezone(tz)
    norm = _normalize_digits(text).strip()
    lowered = norm.lower()

    # 1. Relative offsets: "in N minutes/hours" / "N ನಿಮಿಷದಲ್ಲಿ" / "N मिनट में"
    rel_min = re.search(r"(?:in\s+)?(\d+)\s*(?:minutes?|mins?|ನಿಮಿಷದಲ್ಲಿ|ನಿಮಿಷ|मिनट|nimishadalli|nimisham)", lowered)
    if rel_min:
        minutes = max(1, int(rel_min.group(1)))
        return (local_now + timedelta(minutes=minutes)).astimezone(timezone.utc)

    rel_hour = re.search(r"(?:in\s+)?(\d+)\s*(?:hours?|hrs?|ಗಂಟೆಯಲ್ಲಿ|ಗಂಟೆ|घंटे|घंटों)", lowered)
    if rel_hour and not any(k in lowered for k in ["ಗಂಟೆಗೆ", "बजे", "am", "pm", ":"]):
        hours = max(1, int(rel_hour.group(1)))
        return (local_now + timedelta(hours=hours)).astimezone(timezone.utc)

    if any(p in lowered for p in ["half an hour", "आधे घंटे", "ಅರ್ಧ ಗಂಟೆ"]):
        return (local_now + timedelta(minutes=30)).astimezone(timezone.utc)

    # 2. Day offset (native scripts + romanized Kanglish/Hinglish/Tanglish/Telugu/Malayalam)
    day_offset = 0
    has_explicit_day = False
    if any(re.search(rf"(?<!\w){re.escape(k)}(?!\w)", lowered) for k in ["day after tomorrow", "ನಾಡಿದ್ದು", "परसों", "naadiddu", "parso", "ellundi"]):
        day_offset = 2
        has_explicit_day = True
    elif any(re.search(rf"(?<!\w){re.escape(k)}(?!\w)", lowered) for k in ["tomorrow", "ನಾಳೆ", "कल", "naale", "naalai", "repu", "kal"]):
        day_offset = 1
        has_explicit_day = True
    elif any(re.search(rf"(?<!\w){re.escape(k)}(?!\w)", lowered) for k in ["today", "ಇಂದು", "ಇವತ್ತು", "आज", "tonight", "ivattu", "indru", "eeroju", "innu", "aaj"]):
        day_offset = 0
        has_explicit_day = True

    # 3. Explicit clock time (HH:MM or H am/pm or H ಗಂಟೆಗೆ or word बजे)
    hour: Optional[int] = None
    minute: int = 0

    colon_match = re.search(r"\b(\d{1,2}):(\d{2})\s*(am|pm|a\.m\.|p\.m\.)?", lowered)
    if colon_match:
        hour = int(colon_match.group(1))
        minute = int(colon_match.group(2))
        ampm = (colon_match.group(3) or "").replace(".", "")
    else:
        ampm = ""
        clock_match = re.search(r"\b(?:at\s+)?(\d{1,2})\s*(am|pm|a\.m\.|p\.m\.)\b", lowered)
        if clock_match:
            hour = int(clock_match.group(1))
            ampm = clock_match.group(2).replace(".", "")
        else:
            ind_match = re.search(r"(\d{1,2})\s*(?:ಗಂಟೆಗೆ|ಗಂಟೆ|ಬಜೆ|बजे|मणि|மணிக்கு|గంటలకు|മണിക്ക്|gantege|baje|mani|o'clock)", lowered)
            if ind_match:
                hour = int(ind_match.group(1))
            else:
                for word, val in _NUMBER_WORDS.items():
                    if re.search(rf"{re.escape(word)}\s*(?:ಗಂಟೆಗೆ|ಗಂಟೆ|बजे|gantege|baje|o'clock)", lowered):
                        hour = val
                        break

    # Period of day hints
    is_morning = any(k in lowered for k in ["ಬೆಳಿಗ್ಗೆ", "ಬೆಳಗ್ಗೆ", "सुबह", "सवेरे", "morning", "beligge", "subah", "kaalai", "udayam"])
    is_afternoon = any(k in lowered for k in ["ಮಧ್ಯಾಹ್ನ", "दोपहर", "afternoon", "madhyahna", "dopahar", "madhiyam"])
    is_evening_night = any(k in lowered for k in ["ಸಂಜೆ", "ರಾತ್ರಿ", "शाम", "रात", "evening", "night", "tonight", "sanje", "rathri", "shaam", "raat", "maalai"])

    if hour is None:
        if is_morning:
            hour = 8
        elif is_afternoon:
            hour = 14
        elif is_evening_night:
            hour = 19
        elif has_explicit_day:
            hour = 9
        else:
            return None

    # Validate & adjust 12h -> 24h
    if minute > 59:
        minute = 0
    if ampm == "pm" and hour < 12:
        hour += 12
    elif ampm == "am" and hour == 12:
        hour = 0
    elif not ampm:
        if (is_evening_night or is_afternoon) and 1 <= hour <= 11:
            hour += 12
        elif is_morning and hour == 12:
            hour = 0

    if hour > 23:
        return None

    target_date = (local_now + timedelta(days=day_offset)).date()
    candidate = datetime(
        year=target_date.year,
        month=target_date.month,
        day=target_date.day,
        hour=hour,
        minute=minute,
        tzinfo=tz,
    )
    if not has_explicit_day and candidate <= local_now:
        candidate += timedelta(days=1)

    return candidate.astimezone(timezone.utc)


def _format_local_datetime(dt_utc: datetime, tz_name: str, lang: str) -> str:
    local_dt = dt_utc.astimezone(_get_zone(tz_name))
    time_str = local_dt.strftime("%I:%M %p").lstrip("0")
    date_str = local_dt.strftime("%d %b %Y")
    return f"{date_str} at {time_str}" if lang == "en" else f"{date_str}, {time_str}"


def _clean_note_content(text: str) -> str:
    cleaned = text.strip()
    patterns = [
        r"^(?:please\s+)?(?:save|create|take|add|make|write)\s+(?:a\s+)?note(?:\s+(?:about|for|that|saying))?[\s:,-]*",
        r"^(?:मेरा\s+|एक\s+)?नोट\s*(?:सेव\s*करो|लिखो|बनाओ|रखो)\s*(?:कि|के\s*बारे\s*में)?[\s:,-]*",
        r"^(?:मैंने\s+जो\s+कहा\s+उसे\s+)?नोट्स\s+में\s+सेव\s*करो[\s:,-]*",
        r"^(.+?)\s+के\s+बारे\s+में\s+नोट\s+सेव\s+करो[।.!]*$",
        r"^ನಾನು\s+ಹೇಳುವುದನ್ನು\s+ನೋಟ್ಸ್[‌\u200c]*ನಲ್ಲಿ\s+ಸೇವ್\s+ಮಾಡು[।.!]*$",
        r"^(.+?)\s+ಬಗ್ಗೆ\s+ನೋಟ್\s*(?:ಸೇವ್\s*ಮಾಡು|ಬರೆ|ಸೇರಿಸು)[।.!]*$",
        r"^(?:ನೋಟ್\s*(?:ಸೇವ್\s*ಮಾಡು|ಬರೆ|ಸೇರಿಸು))[\s:,-]*",
    ]
    for pat in patterns:
        m = re.match(pat, cleaned, re.IGNORECASE)
        if m:
            if m.lastindex and m.group(1):
                return m.group(1).strip(" .।!")
            cleaned = re.sub(pat, "", cleaned, count=1, flags=re.IGNORECASE).strip(" .।!")
            break
    # Handle generic "save what I say" prompt that lacks content
    generic_only = [
        "save a note", "take a note", "make a note",
        "नोट सेव करो", "नोट लिखो",
        "ನಾನು ಹೇಳುವುದನ್ನು ನೋಟ್ಸ್‌ನಲ್ಲಿ ಸೇವ್ ಮಾಡು", "ನೋಟ್ ಸೇವ್ ಮಾಡು",
    ]
    if cleaned.lower().strip(" .।!") in generic_only:
        return ""
    return cleaned


def _clean_task_text(text: str) -> str:
    cleaned = text.strip()
    patterns = [
        r"^(?:please\s+)?(?:add|create|make)\s+(?:a\s+)?(?:new\s+)?(?:task|todo|to-do)(?:\s+to)?[\s:,-]*",
        r"^(?:मेरा\s+|नया\s+)?काम\s*(?:जोड़ो|बनाओ|लिखो|डालो)[\s:,-]*",
        r"^(?:आज\s+के\s+काम\s+में\s+)(.+?)(?:\s*जोड़ो|\s*लिखो)[।.!]*$",
        r"^(.+?)\s+ಕೆಲಸವನ್ನು\s+ಸೇರಿಸು[।.!]*$",
        r"^(?:ಕೆಲಸ|ಟಾಸ್ಕ್)\s*(?:ಸೇರಿಸು|ಹಾಕು)[\s:,-]*",
    ]
    for pat in patterns:
        m = re.match(pat, cleaned, re.IGNORECASE)
        if m:
            if m.lastindex and m.group(1):
                return m.group(1).strip(" .।!")
            cleaned = re.sub(pat, "", cleaned, count=1, flags=re.IGNORECASE).strip(" .।!")
            break
    return cleaned


def _extract_reminder_title(text: str, lang: str) -> str:
    cleaned = _normalize_digits(text).strip()
    noise_patterns = [
        r"\b(?:please\s+)?remind\s+me\s+(?:to\s+)?",
        r"\b(?:set|create|add)\s+(?:a\s+)?reminder\s+(?:to|for|about)?\s*",
        r"\bremind\s+(?:maadu|maadi|karo|cheyi|pannu|pannunga)\b",
        r"\b(?:day\s+after\s+tomorrow|tomorrow|today|tonight|morning|afternoon|evening|night)\b",
        r"\b(?:naale|naadiddu|ivattu|naalai|repu|kal|parso|aaj|beligge|sanje|rathri|subah|shaam|raat)\b",
        r"\b(?:ge|gantege|maadoke|maadu|maadi|karo|pannu|cheyi|baje|yaad\s+dilao|yaad\s+dilana|mujhe)\b",
        r"\bin\s+\d+\s*(?:minutes?|mins?|hours?|hrs?|nimishadalli|nimisham)\b",
        r"\bat\s+\d{1,2}(?::\d{2})?\s*(?:am|pm|a\.m\.|p\.m\.)?\b",
        r"\b\d{1,2}(?::\d{2})?\s*(?:am|pm|a\.m\.|p\.m\.)\b",
        r"(?:मुझे|कल|आज|परसों|सुबह|दोपहर|शाम|रात|बजे|में|मिनट|घंटे|को|की|याद\s*दिलाना|याद\s*दिलाओ|रिमाइंडर\s*सेट\s*करो)",
        r"(?:ನನಗೆ|ನಾಳೆ|ಇಂದು|ಇವತ್ತು|ನಾಡಿದ್ದು|ಬೆಳಿಗ್ಗೆ|ಬೆಳಗ್ಗೆ|ಮಧ್ಯಾಹ್ನ|ಸಂಜೆ|ರಾತ್ರಿ|ಗಂಟೆಗೆ|ಗಂಟೆ|ನಿಮಿಷದಲ್ಲಿ|ನೆನಪಿಸು|ನೆನಪಿಸಿ|ರಿಮೈಂಡರ್\s*ಸೆಟ್\s*ಮಾಡು)",
    ]
    for pat in noise_patterns:
        cleaned = re.sub(pat, " ", cleaned, flags=re.IGNORECASE)
    for word in _NUMBER_WORDS:
        if any(ch in word for ch in text):
            cleaned = re.sub(rf"(?<!\w){re.escape(word)}(?!\w)", " ", cleaned, flags=re.IGNORECASE)
    cleaned = re.sub(r"\b\d+\b", " ", cleaned)
    cleaned = re.sub(r"[\s,।.!]+", " ", cleaned).strip()
    if len(cleaned) < 2:
        return _loc(_RESPONSES["default_reminder_title"], lang)
    return cleaned[:160]


class IntentEngine:
    """
    Multilingual structured intent router for SWARA AI.
    Executes productivity, translation, memory, date/time, and assistant-help actions cleanly
    across English, Hindi, Kannada, Tamil, Telugu, and Malayalam (including code-switching).
    """

    def __init__(self, db: AsyncSession, user: User):
        self.db = db
        self.user = user

    async def process(
        self,
        text: str,
        language: str = "en",
        timezone_name: Optional[str] = None,
    ) -> IntentResult:
        lang = language if language in ("en", "hi", "kn", "ta", "te", "ml") else "en"
        tz_name = timezone_name or getattr(self.user, "timezone", None) or "Asia/Kolkata"
        raw = (text or "").strip()
        lower = raw.lower()

        # 1. Help / Capabilities
        if self._matches_help(lower, raw):
            return IntentResult(
                handled=True,
                intent="EXPLAIN_FEATURES",
                reply_text=_loc(_RESPONSES["help"], lang),
                language=lang,
            )

        # 2. Current Time / Date
        if self._matches_datetime(lower, raw):
            return self._handle_datetime(lang, tz_name)

        # 3. Translation (offline phrasebook + LLM fallback notice)
        if self._matches_translate(lower, raw):
            return self._handle_translate(raw, lang)

        # 4. Reminders (List / Update Follow-Up / Create)
        if self._matches_get_reminders(lower, raw):
            return await self._handle_get_reminders(lang, tz_name)

        if self._matches_update_reminder(lower, raw):
            return await self._handle_update_reminder(raw, lang, tz_name)

        if self._matches_create_reminder(lower, raw):
            return await self._handle_create_reminder(raw, lang, tz_name)

        # 5. Notes (Search / List / Create)
        if self._matches_search_notes(lower, raw):
            return await self._handle_search_notes(raw, lang)

        if self._matches_get_notes(lower, raw):
            return await self._handle_get_notes(lang)

        if self._matches_create_note(lower, raw):
            return await self._handle_create_note(raw, lang)

        # 6. Tasks (Complete / Create / List)
        if self._matches_complete_task(lower, raw):
            return await self._handle_complete_task(raw, lang)

        if self._matches_create_task(lower, raw):
            return await self._handle_create_task(raw, lang)

        if self._matches_get_tasks(lower, raw):
            return await self._handle_get_tasks(lang)

        # 7. Memory (Recall / Save)
        if self._matches_get_memory(lower, raw):
            return await self._handle_get_memory(raw, lang)

        if self._matches_save_memory(lower, raw):
            return await self._handle_save_memory(raw, lang)

        return IntentResult(handled=False, intent="GENERAL_CHAT", reply_text="", language=lang)

    # ── Intent Classifiers ────────────────────────────────────────────────────

    def _matches_help(self, lower: str, raw: str) -> bool:
        return any(
            k in lower or k in raw
            for k in [
                "what can you do", "help me", "how do i use",
                "तुम क्या कर सकते", "आप क्या कर सकते", "मदद",
                "ನೀನು ಏನು ಮಾಡಬಹುದು", "ನೀವು ಏನು ಮಾಡಬಹುದು", "ಸಹಾಯ",
            ]
        )

    def _matches_datetime(self, lower: str, raw: str) -> bool:
        return any(
            k in lower or k in raw
            for k in [
                "what time is it", "current time", "today's date", "what is the date", "what day is today",
                "कितना बजा", "समय क्या", "आज की तारीख", "तारीख क्या",
                "ಸಮಯ ಎಷ್ಟು", "ಈಗ ಟೈಮ್", "ಇವತ್ತಿನ ದಿನಾಂಕ", "ದಿನಾಂಕ ಯಾವುದು",
            ]
        )

    def _matches_translate(self, lower: str, raw: str) -> bool:
        return any(
            k in lower or k in raw
            for k in [
                "translate ", "how do you say ", "how to say ", "meaning of ",
                "अनुवाद", "अर्थ क्या", "अंग्रेजी में", "हिंदी में", "कन्नड़ में", "तमिल में",
                "ಅನುವಾದ", "ಅರ್ಥ ಏನು", "ಕನ್ನಡದಲ್ಲಿ", "ಹಿಂದಿಯಲ್ಲಿ", "ತಮಿಳಿನಲ್ಲಿ",
            ]
        )

    def _matches_get_reminders(self, lower: str, raw: str) -> bool:
        has_rem = any(k in lower or k in raw for k in ["reminder", "reminders", "रिमाइंडर", "ರಿಮೈಂಡರ್"])
        is_query = any(k in lower or k in raw for k in ["show", "list", "what", "my", "दिखाओ", "बताओ", "ತೋರಿಸು", "ಹೇಳು"])
        is_mutate = any(
            k in lower or k in raw
            for k in ["set", "remind me", "create", "add", "change", "update", "move", "reschedule", "लगाओ", "सेट", "बदलो", "ಸೆಟ್", "ಬದಲಾಯಿಸು"]
        )
        return has_rem and is_query and not is_mutate

    def _matches_update_reminder(self, lower: str, raw: str) -> bool:
        has_update = any(
            k in lower or k in raw
            for k in [
                "change that reminder", "change my reminder", "change the reminder", "change reminder",
                "update that reminder", "update my reminder", "update reminder",
                "move that reminder", "move my reminder", "reschedule reminder", "reschedule that reminder",
                "रिमाइंडर बदलो", "रिमाइंडर का समय बदल", "ರಿಮೈಂಡರ್ ಬದಲಾಯಿಸು", "ಸಮಯ ಬದಲಾಯಿಸು",
            ]
        )
        return has_update

    def _matches_create_reminder(self, lower: str, raw: str) -> bool:
        if self._matches_update_reminder(lower, raw):
            return False
        is_query = any(k in lower or k in raw for k in ["what are my", "show my reminders", "list reminders"])
        if is_query:
            return False
        return any(
            k in lower or k in raw
            for k in [
                "remind me", "set a reminder", "create a reminder", "add a reminder", "reminder to", "reminder at", "reminder for",
                "remind maadu", "remind maadi", "remind karo", "remind cheyi", "remind pannu",
                "याद दिलाना", "याद दिलाओ", "रिमाइंडर सेट",
                "ನೆನಪಿಸು", "ನೆನಪಿಸಿ", "ರಿಮೈಂಡರ್ ಸೆಟ್", "ರಿಮೈಂಡರ್ ಹಾಕು",
            ]
        )

    def _matches_search_notes(self, lower: str, raw: str) -> bool:
        has_note = any(k in lower or k in raw for k in ["note", "notes", "नोट", "नोट्स", "ನೋಟ್", "ನೋಟ್ಸ್"])
        has_search = any(k in lower or k in raw for k in ["search", "find", "ढूंढ", "खोज", "ಹುಡುಕು"])
        return has_note and has_search

    def _matches_get_notes(self, lower: str, raw: str) -> bool:
        has_note = any(k in lower or k in raw for k in ["note", "notes", "नोट", "नोट्स", "ನೋಟ್", "ನೋಟ್ಸ್"])
        is_query = any(
            k in lower or k in raw
            for k in ["show", "list", "read", "my notes", "दिखाओ", "पढ़ो", "बताओ", "ತೋರಿಸು", "ಓದು", "ಹೇಳು"]
        )
        is_create = any(
            k in lower or k in raw
            for k in ["save", "create", "take", "write", "सेव", "लिखो", "ಸೇವ್", "ಬರೆ"]
        )
        return has_note and is_query and not is_create

    def _matches_create_note(self, lower: str, raw: str) -> bool:
        has_note = any(k in lower or k in raw for k in ["note", "notes", "नोट", "नोट्स", "ನೋಟ್", "ನೋಟ್ಸ್"])
        is_create = any(
            k in lower or k in raw
            for k in ["save", "create", "take", "add", "write", "make", "सेव", "लिखो", "बनाओ", "ಸೇವ್", "ಬರೆ", "ಸೇರಿಸು"]
        )
        return has_note and is_create

    def _matches_complete_task(self, lower: str, raw: str) -> bool:
        has_task = any(k in lower or k in raw for k in ["task", "todo", "काम", "ಕೆಲಸ", "ಟಾಸ್ಕ್"])
        is_done = any(k in lower or k in raw for k in ["complete", "done", "finish", "mark", "पूरा", "खत्म", "ಪೂರ್ಣ", "ಮುಗಿಸು"])
        return has_task and is_done

    def _matches_create_task(self, lower: str, raw: str) -> bool:
        has_task = any(k in lower or k in raw for k in ["task", "todo", "to-do", "काम", "ಕೆಲಸ", "ಟಾಸ್ಕ್"])
        is_create = any(k in lower or k in raw for k in ["add", "create", "new", "make", "जोड़", "बनाओ", "लिखो", "ಸೇರಿಸು", "ಹಾಕು"])
        is_query = any(k in lower or k in raw for k in ["show", "what", "list", "बताओ", "दिखाओ", "ಹೇಳು", "ತೋರಿಸು"])
        return has_task and is_create and not is_query

    def _matches_get_tasks(self, lower: str, raw: str) -> bool:
        return any(
            k in lower or k in raw
            for k in [
                "my tasks", "pending tasks", "today's tasks", "show tasks", "what are my tasks",
                "todo list", "to-do list",
                "मेरे काम", "आज के मेरे काम", "पेंडिंग काम", "काम बताओ", "काम दिखाओ",
                "ನನ್ನ ಕೆಲಸ", "ಇಂದಿನ ಕೆಲಸ", "ಬಾಕಿ ಕೆಲಸ", "ಕೆಲಸಗಳನ್ನು ಹೇಳು", "ಕೆಲಸಗಳನ್ನು ತೋರಿಸು",
            ]
        )

    def _matches_get_memory(self, lower: str, raw: str) -> bool:
        return any(
            k in lower or k in raw
            for k in [
                "what do you remember", "what do you know about me", "my memories", "show my memory",
                "क्या याद है", "मेरे बारे में क्या", "मेरी यादें",
                "ನೀನು ಏನು ನೆನಪಿ", "ನನ್ನ ಬಗ್ಗೆ ನಿನಗೆ ಏನು ಗೊತ್ತು", "ನನ್ನ ನೆನಪುಗಳು",
            ]
        )

    def _matches_save_memory(self, lower: str, raw: str) -> bool:
        return any(
            k in lower or k in raw
            for k in [
                "remember that", "remember my", "save to memory", "note that i ",
                "याद रखो", "याद रखना", "ध्यान रखो",
                "ನೆನಪಿಟ್ಟುಕೊ", "ನೆನಪಿಡು", "ಜ್ಞಾಪಕ ಇಟ್ಟುಕೊ",
            ]
        )

    # ── Handlers ──────────────────────────────────────────────────────────────

    def _handle_datetime(self, lang: str, tz_name: str) -> IntentResult:
        now_local = datetime.now(_get_zone(tz_name))
        date_str = now_local.strftime("%A, %d %B %Y")
        time_str = now_local.strftime("%I:%M %p").lstrip("0")
        replies = {
            "en": f"It is {time_str} on {date_str}.",
            "hi": f"अभी {time_str} बजे हैं, और तारीख {date_str} है।",
            "kn": f"ಈಗ ಸಮಯ {time_str}, ಇವತ್ತಿನ ದಿನಾಂಕ {date_str}.",
            "ta": f"இப்போது நேரம் {time_str}, தேதி {date_str}.",
            "te": f"ఇప్పుడు సమయం {time_str}, తేదీ {date_str}.",
            "ml": f"ഇപ്പോൾ സമയം {time_str}, തീയതി {date_str}.",
        }
        return IntentResult(handled=True, intent="GET_DATETIME", reply_text=_loc(replies, lang), language=lang)

    def _handle_translate(self, raw: str, lang: str) -> IntentResult:
        cleaned = raw.strip()
        target_iso: Optional[str] = None
        phrase: Optional[str] = None

        # Match quoted or unquoted phrase + target language, e.g. "Translate 'Good morning' into Tamil."
        pat_en = re.search(
            r"(?:translate|how\s+do\s+you\s+say|how\s+to\s+say|meaning\s+of)\s+['\"“”]?(.+?)['\"“”]?\s+(?:into|in|to)\s+([a-zA-Z\u0900-\u0D7F]+)[?.!।]*$",
            cleaned,
            re.IGNORECASE,
        )
        if pat_en:
            phrase = pat_en.group(1).strip(" '\",.।?!")
            target_word = pat_en.group(2).strip().lower()
            target_iso = _LANG_TARGET_ALIASES.get(target_word)

        if not target_iso:
            for alias, iso in _LANG_TARGET_ALIASES.items():
                if re.search(rf"\b{re.escape(alias)}\b", cleaned.lower()):
                    target_iso = iso
                    break

        target_iso = target_iso or ("hi" if lang == "en" else lang)
        target_name = _LANG_DISPLAY_NAME.get(target_iso, "English")

        if not phrase:
            stripped = re.sub(
                r"\b(translate|into|in|to|how do you say|how to say|meaning of|english|hindi|kannada|tamil|telugu|malayalam)\b",
                " ",
                cleaned,
                flags=re.IGNORECASE,
            )
            phrase = re.sub(r"[\s'\"“”?.!।]+", " ", stripped).strip()

        norm_key = (phrase or "").lower().strip(" '\",.?!।")
        if norm_key in _PHRASEBOOK:
            translated = _PHRASEBOOK[norm_key].get(target_iso, _PHRASEBOOK[norm_key]["en"])
            reply = f"Translation to {target_name}: \"{phrase}\" -> {translated}"
            return IntentResult(
                handled=True,
                intent="TRANSLATE_TEXT",
                reply_text=reply,
                language=target_iso,
                action_payload={
                    "type": "translation",
                    "source_text": phrase,
                    "translated_text": translated,
                    "target_language": target_iso,
                },
            )

        if settings.is_ai_configured:
            # Let full GeminiProvider handle open-ended sentence translation
            return IntentResult(handled=False, intent="TRANSLATE_TEXT", reply_text="", language=lang)

        sample_list = ", ".join(f"'{k}'" for k in ["Good morning", "Thank you", "How are you", "Help", "Medicine", "Electricity bill"])
        return IntentResult(
            handled=True,
            intent="TRANSLATE_TEXT",
            reply_text=(
                f"GEMINI_API_KEY is not set for open-ended {target_name} translation. "
                f"Built-in offline phrasebook currently translates everyday phrases such as {sample_list} across English, Kannada, Hindi, Tamil, Telugu, and Malayalam."
            ),
            language=lang,
        )

    async def _handle_create_reminder(self, raw: str, lang: str, tz_name: str) -> IntentResult:
        trigger_utc = parse_reminder_datetime(raw, tz_name=tz_name)
        if not trigger_utc:
            return IntentResult(
                handled=True,
                intent="CREATE_REMINDER_CLARIFY",
                reply_text=_loc(_RESPONSES["need_reminder_time"], lang),
                language=lang,
            )

        title = _extract_reminder_title(raw, lang)
        reminder = Reminder(
            id=str(uuid.uuid4()),
            user_id=self.user.id,
            title=title,
            message=title,
            trigger_at=trigger_utc,
            timezone=tz_name,
            status="PENDING",
            is_completed=False,
            language=lang,
        )
        self.db.add(reminder)
        await self.db.commit()
        await self.db.refresh(reminder)

        when_str = _format_local_datetime(trigger_utc, tz_name, lang)
        replies = {
            "en": f"Your reminder is set for {when_str} to {title}.",
            "hi": f"ठीक है, मैं आपको {when_str} पर {title} की याद दिलाऊँगी।",
            "kn": f"ಸರಿ, {when_str} ಕ್ಕೆ {title} ಬಗ್ಗೆ ನಾನು ನಿಮಗೆ ನೆನಪಿಸುತ್ತೇನೆ.",
            "ta": f"சரி, {when_str} மணிக்கு {title} குறித்து நினைவூட்டுகிறேன்.",
            "te": f"సరే, {when_str} కు {title} గురించి మీకు గుర్తు చేస్తాను.",
            "ml": f"ശരി, {when_str} നു {title} എന്നതിനെക്കുറിച്ച് ഞാൻ ഓർമ്മിപ്പിക്കാം.",
        }
        return IntentResult(
            handled=True,
            intent="CREATE_REMINDER",
            reply_text=_loc(replies, lang),
            language=lang,
            action_payload={
                "type": "reminder_created",
                "id": str(reminder.id),
                "title": reminder.title,
                "message": reminder.message,
                "trigger_at": trigger_utc.isoformat(),
                "timezone": tz_name,
                "language": lang,
            },
        )

    async def _handle_update_reminder(self, raw: str, lang: str, tz_name: str) -> IntentResult:
        stmt = (
            select(Reminder)
            .where(Reminder.user_id == self.user.id, Reminder.is_completed == False)  # noqa: E712
            .order_by(Reminder.updated_at.desc(), Reminder.trigger_at.asc())
            .limit(10)
        )
        reminders = (await self.db.execute(stmt)).scalars().all()
        if not reminders:
            return IntentResult(
                handled=True,
                intent="UPDATE_REMINDER",
                reply_text=_loc(_RESPONSES["no_reminders"], lang),
                language=lang,
            )

        target = reminders[0]
        lower_raw = raw.lower()
        for r in reminders:
            title_words = [w for w in r.title.lower().split() if len(w) > 3]
            if any(w in lower_raw for w in title_words):
                target = r
                break

        tz = _get_zone(tz_name)
        has_day = _has_explicit_day_hint(_normalize_digits(raw).lower())
        reference_now = None
        if not has_day and target.trigger_at:
            # Keep the target reminder's local calendar day (e.g. tomorrow) when user only speaks a new clock time ("11 AM")
            existing_utc = target.trigger_at if target.trigger_at.tzinfo else target.trigger_at.replace(tzinfo=timezone.utc)
            existing_local = existing_utc.astimezone(tz)
            reference_now = existing_local.replace(hour=0, minute=0, second=0, microsecond=0).astimezone(timezone.utc)

        new_trigger_utc = parse_reminder_datetime(raw, tz_name=tz_name, now=reference_now)
        if not new_trigger_utc:
            return IntentResult(
                handled=True,
                intent="UPDATE_REMINDER_CLARIFY",
                reply_text=_loc(_RESPONSES["need_reminder_time"], lang),
                language=lang,
            )

        target.trigger_at = new_trigger_utc
        await self.db.commit()
        await self.db.refresh(target)

        when_str = _format_local_datetime(new_trigger_utc, tz_name, lang)
        replies = {
            "en": f"Updated your reminder '{target.title}' to {when_str}.",
            "hi": f"आपका रिमाइंडर '{target.title}' अब {when_str} के लिए बदल दिया गया है।",
            "kn": f"ನಿಮ್ಮ '{target.title}' ರಿಮೈಂಡರ್ ಅನ್ನು {when_str} ಕ್ಕೆ ಬದಲಾಯಿಸಲಾಗಿದೆ.",
            "ta": f"உங்கள் '{target.title}' நினைவூட்டல் {when_str} க்கு மாற்றப்பட்டது.",
            "te": f"మీ '{target.title}' రిమైండర్ {when_str} కు మార్చబడింది.",
            "ml": f"നിങ്ങളുടെ '{target.title}' ഓർമ്മപ്പെടുത്തൽ {when_str} ലേക്ക് മാറ്റി.",
        }
        return IntentResult(
            handled=True,
            intent="UPDATE_REMINDER",
            reply_text=_loc(replies, lang),
            language=lang,
            action_payload={
                "type": "reminder_updated",
                "id": str(target.id),
                "title": target.title,
                "message": target.message,
                "trigger_at": new_trigger_utc.isoformat(),
                "timezone": tz_name,
                "language": lang,
            },
        )

    async def _handle_get_reminders(self, lang: str, tz_name: str) -> IntentResult:
        stmt = (
            select(Reminder)
            .where(Reminder.user_id == self.user.id, Reminder.is_completed == False)  # noqa: E712
            .order_by(Reminder.trigger_at.asc())
            .limit(10)
        )
        result = await self.db.execute(stmt)
        reminders = result.scalars().all()
        if not reminders:
            return IntentResult(handled=True, intent="GET_REMINDERS", reply_text=_loc(_RESPONSES["no_reminders"], lang), language=lang)

        items = [f"{r.title} ({_format_local_datetime(r.trigger_at, tz_name, lang)})" for r in reminders]
        joined = "; ".join(items)
        replies = {
            "en": f"You have {len(reminders)} upcoming reminder(s): {joined}.",
            "hi": f"आपके {len(reminders)} रिमाइंडर हैं: {joined}।",
            "kn": f"ನಿಮ್ಮ ಬಳಿ {len(reminders)} ರಿಮೈಂಡರ್‌ಗಳಿವೆ: {joined}.",
            "ta": f"உங்களிடம் {len(reminders)} நினைவூட்டல்கள் உள்ளன: {joined}.",
            "te": f"మీ వద్ద {len(reminders)} రిమైండర్లు ఉన్నాయి: {joined}.",
            "ml": f"നിങ്ങൾക്ക് {len(reminders)} ഓർമ്മപ്പെടുത്തലുകൾ ഉണ്ട്: {joined}.",
        }
        return IntentResult(
            handled=True,
            intent="GET_REMINDERS",
            reply_text=_loc(replies, lang),
            language=lang,
            action_payload={"type": "reminders_listed", "count": len(reminders)},
        )

    async def _handle_create_note(self, raw: str, lang: str) -> IntentResult:
        content = _clean_note_content(raw)
        if not content:
            return IntentResult(
                handled=True,
                intent="CREATE_NOTE_CLARIFY",
                reply_text=_loc(_RESPONSES["need_note_content"], lang),
                language=lang,
            )
        title = content[:60].strip()
        note = Note(
            id=str(uuid.uuid4()),
            user_id=self.user.id,
            title=title,
            content=content,
            language=lang,
        )
        self.db.add(note)
        await self.db.commit()
        await self.db.refresh(note)

        replies = {
            "en": f"Saved your note: {title}.",
            "hi": f"मैंने आपका नोट सेव कर लिया है: {title}।",
            "kn": f"ನಿಮ್ಮ ನೋಟ್ ಸೇವ್ ಮಾಡಲಾಗಿದೆ: {title}.",
            "ta": f"உங்கள் குறிப்பு சேமிக்கப்பட்டது: {title}.",
            "te": f"మీ నోట్ సేవ్ చేయబడింది: {title}.",
            "ml": f"നിങ്ങളുടെ കുറിപ്പ് സേവ് ചെയ്തു: {title}.",
        }
        return IntentResult(
            handled=True,
            intent="CREATE_NOTE",
            reply_text=_loc(replies, lang),
            language=lang,
            action_payload={"type": "note_created", "id": str(note.id), "title": note.title},
        )

    async def _handle_get_notes(self, lang: str) -> IntentResult:
        stmt = (
            select(Note)
            .where(Note.user_id == self.user.id)
            .order_by(Note.is_pinned.desc(), Note.updated_at.desc())
            .limit(8)
        )
        notes = (await self.db.execute(stmt)).scalars().all()
        if not notes:
            return IntentResult(handled=True, intent="GET_NOTES", reply_text=_loc(_RESPONSES["no_notes"], lang), language=lang)

        titles = ", ".join(n.title for n in notes)
        replies = {
            "en": f"Here are your {len(notes)} saved note(s): {titles}.",
            "hi": f"आपके {len(notes)} नोट्स ये हैं: {titles}।",
            "kn": f"ನಿಮ್ಮ ಬಳಿ ಇರುವ {len(notes)} ನೋಟ್ಸ್ ಇವು: {titles}.",
            "ta": f"உங்களிடம் உள்ள {len(notes)} குறிப்புகள்: {titles}.",
            "te": f"మీ వద్ద ఉన్న {len(notes)} నోట్స్: {titles}.",
            "ml": f"നിങ്ങളുടെ {len(notes)} കുറിപ്പുകൾ ഇവയാണ്: {titles}.",
        }
        return IntentResult(
            handled=True,
            intent="GET_NOTES",
            reply_text=_loc(replies, lang),
            language=lang,
            action_payload={"type": "notes_listed", "count": len(notes)},
        )

    async def _handle_search_notes(self, raw: str, lang: str) -> IntentResult:
        query = re.sub(
            r"\b(search|find|my|notes?|for|about|ढूंढो|खोजो|नोट्स|ಹುಡುಕು|ನೋಟ್ಸ್)\b",
            " ",
            raw,
            flags=re.IGNORECASE,
        )
        query = re.sub(r"\s+", " ", query).strip(" .।!?")
        if not query:
            return await self._handle_get_notes(lang)

        pattern = f"%{query}%"
        stmt = (
            select(Note)
            .where(
                Note.user_id == self.user.id,
                or_(Note.title.ilike(pattern), Note.content.ilike(pattern)),
            )
            .order_by(Note.updated_at.desc())
            .limit(8)
        )
        notes = (await self.db.execute(stmt)).scalars().all()
        if not notes:
            replies = {
                "en": f"I couldn't find any notes matching '{query}'.",
                "hi": f"मुझे '{query}' से जुड़ा कोई नोट नहीं मिला।",
                "kn": f"'{query}' ಗೆ ಸಂಬಂಧಿಸಿದ ಯಾವುದೇ ನೋಟ್ಸ್ ಸಿಗಲಿಲ್ಲ.",
            }
            return IntentResult(handled=True, intent="SEARCH_NOTES", reply_text=_loc(replies, lang), language=lang)

        titles = ", ".join(n.title for n in notes)
        replies = {
            "en": f"Found {len(notes)} note(s) matching '{query}': {titles}.",
            "hi": f"'{query}' के लिए {len(notes)} नोट मिले: {titles}।",
            "kn": f"'{query}' ಕುರಿತು {len(notes)} ನೋಟ್ಸ್ ಸಿಕ್ಕಿವೆ: {titles}.",
        }
        return IntentResult(handled=True, intent="SEARCH_NOTES", reply_text=_loc(replies, lang), language=lang)

    async def _handle_create_task(self, raw: str, lang: str) -> IntentResult:
        task_text = _clean_task_text(raw)
        if not task_text or len(task_text) < 2:
            return IntentResult(
                handled=True,
                intent="CREATE_TASK_CLARIFY",
                reply_text=_loc(_RESPONSES["need_task_title"], lang),
                language=lang,
            )

        todo = Todo(
            id=str(uuid.uuid4()),
            user_id=self.user.id,
            task=task_text,
            language=lang,
        )
        self.db.add(todo)
        await self.db.commit()
        await self.db.refresh(todo)

        replies = {
            "en": f"Added task: {todo.task}.",
            "hi": f"काम जोड़ दिया गया है: {todo.task}।",
            "kn": f"ಕೆಲಸವನ್ನು ಸೇರಿಸಲಾಗಿದೆ: {todo.task}.",
            "ta": f"பணி சேர்க்கப்பட்டது: {todo.task}.",
            "te": f"పని జోడించబడింది: {todo.task}.",
            "ml": f"ടാസ്‌ക് ചേർത്തു: {todo.task}.",
        }
        return IntentResult(
            handled=True,
            intent="CREATE_TASK",
            reply_text=_loc(replies, lang),
            language=lang,
            action_payload={"type": "task_created", "id": str(todo.id), "task": todo.task},
        )

    async def _handle_get_tasks(self, lang: str) -> IntentResult:
        stmt = (
            select(Todo)
            .where(Todo.user_id == self.user.id, Todo.is_completed == False)  # noqa: E712
            .order_by(Todo.priority.desc(), Todo.created_at.desc())
            .limit(10)
        )
        todos = (await self.db.execute(stmt)).scalars().all()
        if not todos:
            return IntentResult(handled=True, intent="GET_TASKS", reply_text=_loc(_RESPONSES["no_tasks"], lang), language=lang)

        items = ", ".join(t.task for t in todos)
        replies = {
            "en": f"You have {len(todos)} pending task(s): {items}.",
            "hi": f"आपके {len(todos)} काम बाकी हैं: {items}।",
            "kn": f"ನಿಮ್ಮ ಇಂದಿನ {len(todos)} ಬಾಕಿ ಕೆಲಸಗಳು ಇವು: {items}.",
            "ta": f"உங்களிடம் {len(todos)} நிலுவைப் பணிகள் உள்ளன: {items}.",
            "te": f"మీకు {len(todos)} పెండింగ్ పనులు ఉన్నాయి: {items}.",
            "ml": f"നിങ്ങൾക്ക് {len(todos)} ബാക്കിയുള്ള ടാസ്ക്കുകൾ ഉണ്ട്: {items}.",
        }
        return IntentResult(
            handled=True,
            intent="GET_TASKS",
            reply_text=_loc(replies, lang),
            language=lang,
            action_payload={"type": "tasks_listed", "count": len(todos)},
        )

    async def _handle_complete_task(self, raw: str, lang: str) -> IntentResult:
        query = re.sub(
            r"\b(mark|complete|finish|done|task|todo|पूरा\s*करो|काम|ಪೂರ್ಣಗೊಳಿಸು|ಕೆಲಸ)\b",
            " ",
            raw,
            flags=re.IGNORECASE,
        )
        query = re.sub(r"\s+", " ", query).strip(" .।!?")

        stmt = (
            select(Todo)
            .where(Todo.user_id == self.user.id, Todo.is_completed == False)  # noqa: E712
            .order_by(Todo.created_at.desc())
        )
        todos = (await self.db.execute(stmt)).scalars().all()
        target = None
        for t in todos:
            if query and query.lower() in t.task.lower():
                target = t
                break
        if target is None and len(todos) == 1:
            target = todos[0]

        if not target:
            replies = {
                "en": "I couldn't find a matching pending task to mark complete.",
                "hi": "पूरा करने के लिए कोई मिलता-जुलता बाकी काम नहीं मिला।",
                "kn": "ಪೂರ್ಣಗೊಳಿಸಲು ಹೊಂದಾಣಿಕೆಯಾಗುವ ಬಾಕಿ ಕೆಲಸ ಸಿಗಲಿಲ್ಲ.",
            }
            return IntentResult(handled=True, intent="COMPLETE_TASK", reply_text=_loc(replies, lang), language=lang)

        target.is_completed = True
        target.completed_at = datetime.now(timezone.utc)
        await self.db.commit()

        replies = {
            "en": f"Marked '{target.task}' as completed.",
            "hi": f"'{target.task}' को पूरा मान लिया गया है।",
            "kn": f"'{target.task}' ಕೆಲಸವನ್ನು ಪೂರ್ಣಗೊಳಿಸಲಾಗಿದೆ.",
        }
        return IntentResult(
            handled=True,
            intent="COMPLETE_TASK",
            reply_text=_loc(replies, lang),
            language=lang,
            action_payload={"type": "task_completed", "id": str(target.id), "task": target.task},
        )

    async def _handle_save_memory(self, raw: str, lang: str) -> IntentResult:
        if _contains_sensitive_secret(raw):
            return IntentResult(
                handled=True,
                intent="SAVE_MEMORY_BLOCKED",
                reply_text=_loc(_RESPONSES["secret_blocked"], lang),
                language=lang,
            )

        fact = re.sub(
            r"^(?:please\s+)?(?:remember\s+(?:that|this)|save\s+to\s+memory|याद\s*रखो(?:\s*कि)?|याद\s*रखना|ನೆನಪಿಟ್ಟುಕೊ|ನೆನಪಿಡು)[\s,:-]*",
            "",
            raw,
            flags=re.IGNORECASE,
        ).strip(" .।!")
        if not fact:
            return IntentResult(
                handled=True,
                intent="SAVE_MEMORY_CLARIFY",
                reply_text=_loc(_RESPONSES["need_memory_fact"], lang),
                language=lang,
            )

        manager = MemoryManager(self.db, str(self.user.id))
        mem = await manager.add_memory(content=fact, memory_type="PREFERENCE", importance_score=7, source="USER_STATED")

        replies = {
            "en": f"Got it. I'll remember: {fact}.",
            "hi": f"ठीक है, मैं यह याद रखूँगी: {fact}।",
            "kn": f"ಸರಿ, ನಾನು ಇದನ್ನು ನೆನಪಿಟ್ಟುಕೊಳ್ಳುತ್ತೇನೆ: {fact}.",
        }
        return IntentResult(
            handled=True,
            intent="SAVE_MEMORY",
            reply_text=_loc(replies, lang),
            language=lang,
            action_payload={"type": "memory_saved", "id": str(mem.id)},
        )

    async def _handle_get_memory(self, raw: str, lang: str) -> IntentResult:
        manager = MemoryManager(self.db, str(self.user.id))
        memories = await manager.get_memories(limit=6, status="ACTIVE")
        if not memories:
            return IntentResult(handled=True, intent="GET_MEMORY", reply_text=_loc(_RESPONSES["no_memories"], lang), language=lang)

        summary = "; ".join(m.content for m in memories[:5])
        replies = {
            "en": f"Here is what I remember for you: {summary}.",
            "hi": f"मुझे आपके बारे में यह बातें याद हैं: {summary}।",
            "kn": f"ನಿಮ್ಮ ಬಗ್ಗೆ ನನಗೆ ನೆನಪಿರುವ ಮಾಹಿತಿ: {summary}.",
        }
        return IntentResult(handled=True, intent="GET_MEMORY", reply_text=_loc(replies, lang), language=lang)
