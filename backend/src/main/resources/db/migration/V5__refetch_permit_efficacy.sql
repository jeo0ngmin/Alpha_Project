-- 허가정보 효능효과가 제목만 있는 항목(<ARTICLE title="..." />)이면 비어 저장됐다. 고친 뒤 다시 받도록 지운다.
DELETE FROM drug_info WHERE source = 'DrugPrdtPrmsnInfoService';
