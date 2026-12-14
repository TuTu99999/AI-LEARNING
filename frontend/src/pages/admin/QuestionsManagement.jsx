import React, { useState, useEffect } from "react";
import ReactQuill from 'react-quill';
import 'react-quill/dist/quill.snow.css';
import './QuillCustom.css';
import {
  createReadingSection,
  addReadingQuestion,
  addReadingQuestionsBatch,
  addListeningQuestionsBatch,
  createSimpleListeningQuestion,
  updateReadingQuestion,
  updateListeningQuestion,
  updateWritingQuestion,
  updateSpeakingQuestion,
  deleteQuestion,
  getQuestionsByExamIdAndSkillType,
  uploadSectionAudio,
} from "../../services/adminQuestionService";
import { getAllExams, getExamPartsByExamId } from "../../services/adminExamService";
import { DJANGO_BASE_URL } from "../../utils/config";
import Alert from "../../components/Alert";

const QuestionsManagement = () => {
  const [questions, setQuestions] = useState([]);
  const [exams, setExams] = useState([]);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState(null);
  const [showModal, setShowModal] = useState(false);
  const [editingQuestion, setEditingQuestion] = useState(null);
  const [selectedExamId, setSelectedExamId] = useState(null);
  const [selectedSkillType, setSelectedSkillType] = useState(null);
  const [imageFile, setImageFile] = useState(null);
  const [imagePreview, setImagePreview] = useState(null);
  const [currentImageUrl, setCurrentImageUrl] = useState(null);
  const [audioFile, setAudioFile] = useState(null);
  const [isSectionMode, setIsSectionMode] = useState(false);
  const [sectionQuestions, setSectionQuestions] = useState([]);
  const [alerts, setAlerts] = useState([]);
  const [readingMode, setReadingMode] = useState('single'); // 'single' | 'createSection' | 'batchQuestions'
  const [listeningMode, setListeningMode] = useState('single'); // 'single' | 'batchQuestions'

  const skillTypes = [
    { value: "LISTENING", label: "Listening" },
    { value: "READING", label: "Reading" },
    { value: "WRITING", label: "Writing" },
    { value: "SPEAKING", label: "Speaking" },
  ];

  const showAlert = (type, message) => {
    const id = Date.now();
    setAlerts(prev => [...prev, { id, type, message }]);
  };

  const removeAlert = (id) => {
    setAlerts(prev => prev.filter(alert => alert.id !== id));
  };

  const [formData, setFormData] = useState({
    examPartId: "",
    questionType: "READING",
    questionNumber: 1,
    questionText: "",
    options: ["", "", "", ""],
    correctTempId: "",
    points: 1,
    explanation: "",
    transcript: "",
    sectionName: "",
    sectionContent: "",
  });

  useEffect(() => {
    fetchExams();
  }, []);

  useEffect(() => {
    if (selectedExamId) {
      fetchExamParts();
    }
  }, [selectedExamId]);

  useEffect(() => {
    if (selectedExamId && selectedSkillType) {
      fetchQuestions();
    }
  }, [selectedExamId, selectedSkillType]);

  const fetchExamParts = async () => {
    if (!selectedExamId) {
      console.log("⚠️ fetchExamParts: No selectedExamId, skipping");
      return;
    }
    
    try {
      console.log("🔍 Fetching exam parts for exam ID:", selectedExamId);
      const response = await getExamPartsByExamId(selectedExamId);
      console.log("📦 Exam parts response:", response);
      
      if (response.code === 200 && response.result) {
        const examParts = response.result.items || [];
        console.log("✅ Fetched exam parts:", examParts);
        console.log("✅ Number of exam parts:", examParts.length);
        
        if (examParts.length === 0) {
          console.warn("⚠️ No exam parts found for exam ID:", selectedExamId);
          showAlert('warning', "Đề thi chưa có phần thi. Hãy thêm tại mục Quản lý phần thi trước.");
        }
        
        // Update the selected exam with examParts
        setExams(prevExams => {
          const updated = prevExams.map(exam => 
            exam.id === parseInt(selectedExamId) 
              ? { ...exam, examParts: examParts }
              : exam
          );
          console.log("🔄 Updated exams state:", updated);
          return updated;
        });
      }
    } catch (err) {
      console.error("❌ Failed to fetch exam parts:", err);
      showAlert('error', "Chưa tải được phần thi. Vui lòng thử lại.");
    }
  };

  const fetchExams = async () => {
    try {
      const response = await getAllExams(1, 100, "id");
      console.log("📦 Fetched exams response:", response);
      if (response.code === 200 && response.result) {
        const examsData = response.result.items || [];
        console.log("📋 Exams data:", examsData);
        console.log("📋 First exam examParts:", examsData[0]?.examParts);
        setExams(examsData);
      }
    } catch (err) {
      console.error("Failed to fetch exams:", err);
    }
  };

  const fetchQuestions = async () => {
    if (!selectedExamId || !selectedSkillType) return;

    try {
      setLoading(true);
      const response = await getQuestionsByExamIdAndSkillType(selectedExamId, selectedSkillType);
      if (response.code === 200) {
        setQuestions(response.result || []);
      }
      setError(null);
    } catch (err) {
      setError("Chưa tải được câu hỏi: " + err.message);
      console.error(err);
    } finally {
      setLoading(false);
    }
  };

  const handleOpenModal = (question = null, sectionMode = false, mode = 'single') => {
    setIsSectionMode(sectionMode);
    
    // Set appropriate mode based on question type
    if (selectedSkillType === 'READING') {
      setReadingMode(mode);
      setListeningMode('single');
    } else if (selectedSkillType === 'LISTENING') {
      setListeningMode(mode);
      setReadingMode('single');
    } else {
      setReadingMode('single');
      setListeningMode('single');
    }
    
    setSectionQuestions([]);
    
    if (question) {
      setEditingQuestion(question);
      
      // Find correct option for READING/LISTENING
      let correctTempId = "";
      if (question.correctOptionId && question.optionRes) {
        const correctIndex = question.optionRes.findIndex(opt => opt.id === question.correctOptionId);
        if (correctIndex >= 0) {
          correctTempId = `temp-${correctIndex}`;
        }
      }
      
      setFormData({
        examPartId: question.examPartId || "",
        questionType: question.skillType || "READING",
        questionNumber: 1,
        questionText: question.content || "",
        options: question.optionRes?.map(opt => opt.content) || ["", "", "", ""],
        correctTempId: correctTempId,
        points: question.maxScore || 1,
        explanation: question.explain || "",
        transcript: question.transcript || "",
        section: question.section || "",
        sectionName: question.section || "",
      });
      setImageFile(null);
      setAudioFile(null);
    } else {
      setEditingQuestion(null);
      setFormData({
        examPartId: "",
        questionType: selectedSkillType || "READING",
        questionNumber: 1,
        questionText: "",
        options: ["", "", "", ""],
        correctTempId: "",
        points: 1,
        explanation: "",
        section: "",
        sectionName: "",
        sectionContent: "",
      });
      setImageFile(null);
      setAudioFile(null);
    }
    setShowModal(true);
  };

  const handleCloseModal = () => {
    setShowModal(false);
    setEditingQuestion(null);
    setImageFile(null);
    setImagePreview(null);
    setCurrentImageUrl(null);
    setAudioFile(null);
    setReadingMode('single');
    setListeningMode('single');
    setSectionQuestions([]);
  };

  const handleInputChange = async (e) => {
    const { name, value } = e.target;
    setFormData((prev) => ({
      ...prev,
      [name]: value,
    }));

    // When section is selected in Upload Section Image mode, fetch current image
    if (name === 'sectionName' && readingMode === 'createSection' && value) {
      try {
        const readingExamPart = exams
          .find(exam => exam.id === parseInt(selectedExamId))
          ?.examParts?.find(part => part.skillType === "READING");
        
        if (readingExamPart) {
          const response = await getQuestionsByExamIdAndSkillType(selectedExamId, "READING");
          const sectionQuestions = response.result?.filter(q => q.section === value) || [];
          
          // Get image URL from any question in the section
          const questionWithImage = sectionQuestions.find(q => q.imageUrl);
          if (questionWithImage) {
            setCurrentImageUrl(questionWithImage.imageUrl);
          } else {
            setCurrentImageUrl(null);
          }
        }
      } catch (error) {
        console.error("Error fetching section image:", error);
      }
    }
  };

  const handleOptionChange = (index, value) => {
    const newOptions = [...formData.options];
    newOptions[index] = value;
    setFormData((prev) => ({
      ...prev,
      options: newOptions,
    }));
  };

  const handleImageChange = (e) => {
    if (e.target.files && e.target.files[0]) {
      const file = e.target.files[0];
      setImageFile(file);
      
      // Create preview URL
      const reader = new FileReader();
      reader.onloadend = () => {
        setImagePreview(reader.result);
      };
      reader.readAsDataURL(file);
    }
  };

  const handleAudioChange = (e) => {
    if (e.target.files && e.target.files[0]) {
      setAudioFile(e.target.files[0]);
    }
  };

  // Note: Audio file is only required for Section Mode (multiple questions sharing one audio)
  // Single listening questions do NOT require audio upload

  const handleAddQuestionToSection = () => {
    // Validate
    const filledOptions = formData.options.filter(opt => opt.trim() !== "");
    if (filledOptions.length === 0) {
      showAlert('error', "Vui lòng thêm ít nhất một phương án");
      return;
    }
    
    if (!formData.correctTempId) {
      showAlert('error', "Vui lòng chọn đáp án đúng");
      return;
    }
    
    // Create options with tempId format (a1, a2, a3, a4)
    const optionsWithTempId = filledOptions.map((content, index) => ({
      tempId: `a${index + 1}`,
      content: content
    }));
    
    // Find correct answer text
    const correctIndex = formData.correctTempId.startsWith('a') 
      ? parseInt(formData.correctTempId.replace("a", "")) - 1
      : parseInt(formData.correctTempId.replace("temp-", ""));
    const correctAnswerText = filledOptions[correctIndex] || filledOptions[0];
    const correctTempId = `a${correctIndex + 1}`;
    
    const newQuestion = {
      content: formData.questionText,
      maxScore: formData.points,
      options: optionsWithTempId,
      correctTempId: correctTempId,
      correctAnswer: correctAnswerText, // For display only
    };
    
    setSectionQuestions([...sectionQuestions, newQuestion]);
    
    // Reset form
    setFormData(prev => ({
      ...prev,
      questionText: "",
      options: ["", "", "", ""],
      correctTempId: "",
      points: 1,
    }));
  };

  const handleRemoveQuestionFromSection = (index) => {
    setSectionQuestions(sectionQuestions.filter((_, i) => i !== index));
  };

  const handleSubmit = async (e) => {
    e.preventDefault();
    console.log("=== Form submitted ===");
    console.log("Form data:", formData);
    console.log("Is section mode:", isSectionMode);
    console.log("Editing question:", editingQuestion);
    console.log("Selected Skill Type:", selectedSkillType);
    console.log("Selected Exam ID:", selectedExamId);
    
    // Clear previous errors
    setError(null);
    
    try {
      console.log("🔍 Checking conditions...");
      console.log("- isSectionMode:", isSectionMode);
      console.log("- formData.questionType:", formData.questionType);
      console.log("- editingQuestion:", editingQuestion);
      
      if (isSectionMode && formData.questionType === "LISTENING") {
        console.log("✓ Entering LISTENING SECTION MODE branch");
        // Section mode - upload audio for section (questions already created)
        if (!audioFile) {
          setError("Vui lòng tải tệp âm thanh cho phần thi");
          return;
        }
        if (!formData.sectionName) {
          setError("Vui lòng chọn phần thi (SECTION1–SECTION5)");
          return;
        }

        // Find examPartId from selected exam
        const listeningExamPart = exams
          .find(exam => exam.id === parseInt(selectedExamId))
          ?.examParts?.find(part => part.skillType === "LISTENING");

        if (!listeningExamPart) {
          setError("Đề thi này chưa có phần Listening");
          return;
        }

        console.log("📤 Uploading audio for section:", formData.sectionName);
        const response = await uploadSectionAudio(
          listeningExamPart.id, 
          formData.sectionName.toUpperCase(), 
          audioFile,
          formData.transcript || null
        );
        showAlert('success', `Đã tải âm thanh cho ${formData.sectionName} (${response.result?.length || 0} câu hỏi đã được cập nhật)`);
      } else if (readingMode === 'createSection') {
        console.log("✓ Entering READING CREATE SECTION MODE branch");
        // Mode 1: Create section with image only
        if (!imageFile) {
          setError("Vui lòng tải ảnh cho phần thi");
          return;
        }
        if (!formData.sectionName || formData.sectionName.trim() === "") {
          setError("Vui lòng nhập tên phần thi");
          return;
        }

        // Find examPartId from selected exam
        const readingExamPart = exams
          .find(exam => exam.id === parseInt(selectedExamId))
          ?.examParts?.find(part => part.skillType === "READING");

        if (!readingExamPart) {
          setError("Đề thi này chưa có phần Reading");
          return;
        }

        console.log("📤 Creating reading section:", formData.sectionName);
        await createReadingSection(readingExamPart.id, formData.sectionName, imageFile);
        showAlert('success', `Đã tạo phần Reading '${formData.sectionName}' kèm ảnh. Bạn có thể thêm câu hỏi vào phần thi này.`);
      } else if (readingMode === 'batchQuestions') {
        console.log("✓ Entering READING BATCH QUESTIONS MODE branch");
        console.log("📊 Section Questions:", sectionQuestions);
        console.log("📝 Section Name:", formData.sectionName);
        
        // Mode 3: Add multiple questions to existing section
        if (!formData.sectionName || formData.sectionName.trim() === "") {
          setError("Vui lòng chọn phần thi");
          return;
        }
        if (sectionQuestions.length === 0) {
          setError("Vui lòng thêm ít nhất một câu hỏi vào bài đọc");
          return;
        }

        // Find examPartId from selected exam
        const readingExamPart = exams
          .find(exam => exam.id === parseInt(selectedExamId))
          ?.examParts?.find(part => part.skillType === "READING");

        if (!readingExamPart) {
          setError("Đề thi này chưa có phần Reading");
          return;
        }

        console.log("📤 Adding questions batch to section:", formData.sectionName);
        console.log("📦 Questions to send:", sectionQuestions);
        const questionsForAPI = sectionQuestions.map(({ correctAnswer, ...rest }) => rest);
        console.log("🚀 Calling API with:", { examPartId: readingExamPart.id, section: formData.sectionName, questions: questionsForAPI });
        const response = await addReadingQuestionsBatch(readingExamPart.id, formData.sectionName, questionsForAPI);
        console.log("✅ API Response:", response);
        
        showAlert('success', `Đã thêm ${response.result?.length || 0} câu hỏi vào phần '${formData.sectionName}'`);
      } else if (listeningMode === 'batchQuestions') {
        console.log("✓ Entering LISTENING BATCH QUESTIONS MODE branch");
        console.log("📊 Section Questions:", sectionQuestions);
        console.log("📝 Section Name:", formData.sectionName);
        
        // Mode: Add multiple listening questions to existing section
        if (!formData.sectionName || formData.sectionName.trim() === "") {
          setError("Vui lòng chọn phần thi");
          return;
        }
        if (sectionQuestions.length === 0) {
          setError("Vui lòng thêm ít nhất một câu hỏi vào phần thi");
          return;
        }

        // Find examPartId from selected exam
        const listeningExamPart = exams
          .find(exam => exam.id === parseInt(selectedExamId))
          ?.examParts?.find(part => part.skillType === "LISTENING");

        if (!listeningExamPart) {
          setError("Đề thi này chưa có phần Listening");
          return;
        }

        console.log("📤 Adding listening questions batch to section:", formData.sectionName);
        console.log("📦 Questions to send:", sectionQuestions);
        const questionsForAPI = sectionQuestions.map(({ correctAnswer, ...rest }) => rest);
        console.log("🚀 Calling API with:", { examPartId: listeningExamPart.id, section: formData.sectionName, questions: questionsForAPI });
        const response = await addListeningQuestionsBatch(listeningExamPart.id, formData.sectionName, questionsForAPI);
        console.log("✅ API Response:", response);
        
        showAlert('success', `Đã thêm ${response.result?.length || 0} câu hỏi Listening vào phần '${formData.sectionName}'`);
      } else if (editingQuestion) {
        console.log("✓ Entering EDIT MODE branch");
        // Edit mode
        if (formData.questionType === "READING") {
          await updateReadingQuestion(editingQuestion.id, formData);
          showAlert('success', "Đã cập nhật câu hỏi Reading");
        } else if (formData.questionType === "LISTENING") {
          await updateListeningQuestion(editingQuestion.id, formData, audioFile);
          showAlert('success', "Đã cập nhật câu hỏi Listening");
        } else if (formData.questionType === "WRITING") {
          const writingData = {
            content: formData.questionText,
            maxScore: formData.points,
            section: formData.sectionName,
            explain: formData.explanation || null
          };
          await updateWritingQuestion(editingQuestion.id, writingData, imageFile);
          showAlert('success', "Đã cập nhật câu hỏi Writing");
        } else if (formData.questionType === "SPEAKING") {
          const speakingData = {
            content: formData.questionText,
            maxScore: formData.points,
            section: formData.sectionName,
            explain: formData.explanation || null
          };
          await updateSpeakingQuestion(editingQuestion.id, speakingData);
          showAlert('success', "Đã cập nhật câu hỏi Speaking");
        }
      } else {
        console.log("✓ Entering SINGLE QUESTION MODE branch");
        // Single question mode - tìm examPartId từ selected exam và skill type
        console.log("📋 Exams array:", exams);
        console.log("🔍 Looking for exam with ID:", selectedExamId, "Type:", typeof selectedExamId);
        
        const selectedExam = exams.find(exam => exam.id === parseInt(selectedExamId));
        console.log("📝 Selected exam:", selectedExam);
        
        if (!selectedExam) {
          console.error("❌ No exam found!");
          setError("Vui lòng chọn đề thi trước");
          return;
        }
        
        console.log("📦 Exam parts:", selectedExam.examParts);
        console.log("🎯 Looking for examPart with skillType:", formData.questionType);
        
        const examPart = selectedExam.examParts?.find(part => part.skillType === formData.questionType);
        console.log("✅ Found examPart:", examPart);
        
        if (!examPart) {
          console.error("❌ No exam part found for this skill type!");
          setError(`Không tìm thấy phần ${formData.questionType} trong đề thi này`);
          return;
        }
        
        console.log("🎉 Using examPart ID:", examPart.id);
        
        // Validation for Reading and Listening only (they need options)
        if (formData.questionType === "READING" || formData.questionType === "LISTENING") {
          console.log("🔍 Validating options:", formData.options);
          const filledOptions = formData.options.filter(opt => opt.trim() !== "");
          console.log("✓ Filled options:", filledOptions, "Count:", filledOptions.length);
          
          if (filledOptions.length === 0) {
            console.error("❌ No options provided");
            setError("Vui lòng thêm ít nhất một phương án");
            return;
          }
          
          console.log("🔍 Checking correctTempId:", formData.correctTempId);
          if (!formData.correctTempId) {
            console.error("❌ No correct answer selected");
            setError("Vui lòng chọn đáp án đúng");
            return;
          }
        }
        
        // Process based on question type
        if (formData.questionType === "READING" || formData.questionType === "LISTENING") {
          // Tạo options với tempId đơn giản (a1, a2, a3, a4...)
          console.log("🔧 Creating options with tempId...");
          const filledOptions = formData.options.filter(opt => opt.trim() !== "");
          const optionsWithTempId = filledOptions.map((content, index) => ({
            tempId: `a${index + 1}`,
            content: content
          }));
          console.log("✓ Options with tempId:", optionsWithTempId);
          
          // Tìm correctTempId tương ứng
          console.log("🔧 Processing correctTempId:", formData.correctTempId);
          const correctIndex = parseInt(formData.correctTempId.replace("temp-", ""));
          const correctTempId = `a${correctIndex + 1}`;
          console.log("✓ Correct index:", correctIndex, "-> Correct tempId:", correctTempId);
          
          // Chuẩn bị data gửi lên backend - đơn giản và rõ ràng
          const requestData = {
            examPartId: examPart.id,
            skillType: formData.questionType,
            content: formData.questionText,
            maxScore: formData.points,
            options: optionsWithTempId,
            correctTempId: correctTempId,
            section: formData.sectionName || null,
            explain: formData.explanation || null
          };
          
          console.log("=== Sending request to API ===");
          console.log("Request data:", JSON.stringify(requestData, null, 2));
          console.log("Question Type check:", formData.questionType);
          
          if (formData.questionType === "READING") {
            // Validate section name is required for reading
            if (!formData.sectionName || formData.sectionName.trim() === "") {
              setError("Câu hỏi Reading cần được gán vào một phần thi");
              return;
            }
            
            console.log("→ Calling addReadingQuestion API...");
            console.log("API URL:", `${DJANGO_BASE_URL}/questions/reading/question`);
            const response = await addReadingQuestion(requestData);
            console.log("✓ Response:", response);
            showAlert('success', `Đã thêm câu hỏi Reading vào phần '${formData.sectionName}'`);
          } else if (formData.questionType === "LISTENING") {
            console.log("→ Calling createSimpleListeningQuestion API...");
            console.log("API URL:", `${DJANGO_BASE_URL}/questions/listening/simple`);
            const response = await createSimpleListeningQuestion(requestData);
            console.log("✓ Response:", response);
            showAlert('success', `Đã tạo câu hỏi Listening${formData.sectionName ? ` trong ${formData.sectionName}` : ''}`);
          }
        } else if (formData.questionType === "WRITING") {
          // Writing question - requires section (task1/task2)
          if (!formData.sectionName) {
            setError("Vui lòng chọn Task 1 hoặc Task 2");
            return;
          }
          if (formData.sectionName === 'task1' && !imageFile) {
            setError("Task 1 cần ảnh biểu đồ");
            return;
          }
          
          const writingData = {
            examPartId: examPart.id,
            skillType: formData.questionType,
            content: formData.questionText,
            maxScore: formData.points,
            section: formData.sectionName,
            explain: formData.explanation || null
          };
          
          console.log("→ Calling createWritingQuestion API...");
          const formDataToSend = new FormData();
          formDataToSend.append('question', new Blob([JSON.stringify(writingData)], { type: 'application/json' }));
          if (imageFile) {
            formDataToSend.append('image', imageFile);
          }
          
          // Get auth token using the same method as other APIs
          const authTokensStr = localStorage.getItem('authTokens');
          let authHeaders = {};
          if (authTokensStr) {
            try {
              const authTokens = JSON.parse(authTokensStr);
              const token = authTokens.token;
              if (token) {
                authHeaders = { 'Authorization': `Bearer ${token}` };
              }
            } catch (e) {
              console.error('Error parsing auth tokens:', e);
            }
          }
          
          const response = await fetch(`${DJANGO_BASE_URL}/questions/writing`, {
            method: 'POST',
            headers: authHeaders,
            body: formDataToSend
          });
          
          if (!response.ok) {
            const errorData = await response.json();
            throw new Error(errorData.message || "Chưa tạo được câu hỏi Writing");
          }
          
          console.log("✓ Writing question created");
          showAlert('success', `Câu hỏi Writing (${formData.sectionName.toUpperCase()}) đã được tạo`);
        } else if (formData.questionType === "SPEAKING") {
          // Speaking question - requires section (part1/part2/part3)
          const speakingData = {
            examPartId: examPart.id,
            skillType: formData.questionType,
            content: formData.questionText,
            maxScore: formData.points,
            section: formData.sectionName || null,
            explain: formData.explanation || null
          };
          
          console.log("→ Calling createSpeakingQuestion API...");
          
          // Get auth token using the same method as other APIs
          const authTokensStr = localStorage.getItem('authTokens');
          let authHeaders = { 'Content-Type': 'application/json' };
          if (authTokensStr) {
            try {
              const authTokens = JSON.parse(authTokensStr);
              const token = authTokens.token;
              if (token) {
                authHeaders['Authorization'] = `Bearer ${token}`;
              }
            } catch (e) {
              console.error('Error parsing auth tokens:', e);
            }
          }
          
          const response = await fetch(`${DJANGO_BASE_URL}/questions/speaking`, {
            method: 'POST',
            headers: authHeaders,
            body: JSON.stringify(speakingData)
          });
          
          if (!response.ok) {
            const errorData = await response.json();
            throw new Error(errorData.message || "Chưa tạo được câu hỏi Speaking");
          }
          
          console.log("✓ Speaking question created");
          showAlert('success', "Đã tạo câu hỏi Speaking");
        } else {
          console.error("❌ Unknown question type:", formData.questionType);
          showAlert('error', `Loại câu hỏi chưa được hỗ trợ: ${formData.questionType}`);
          return;
        }
      }
      
      console.log("Success! Closing modal and fetching questions...");
      handleCloseModal();
      fetchQuestions();
    } catch (err) {
      console.error("Error in handleSubmit:", err);
      showAlert('error', err.response?.data?.message || err.message || "Chưa lưu được câu hỏi");
    }
  };

  const handleDelete = async (questionId) => {
    if (window.confirm("Bạn có chắc muốn xóa câu hỏi này?")) {
      try {
        await deleteQuestion(questionId);
        showAlert('success', "Đã xóa câu hỏi");
        fetchQuestions();
      } catch (err) {
        console.error("Error deleting question:", err);
        showAlert('error', err.response?.data?.message || "Chưa xóa được câu hỏi");
      }
    }
  };

  return (
    <div className="admin-page">
      {/* Alerts Container */}
      <div className="alerts-container">
        {alerts.map(alert => (
          <Alert
            key={alert.id}
            type={alert.type}
            message={alert.message}
            onClose={() => removeAlert(alert.id)}
          />
        ))}
      </div>

      {/* Main Content */}
      <div className="admin-page">
      <div className="admin-page-header">
        <h1>Quản lý câu hỏi</h1>
        <div style={{ display: "flex", gap: "10px", flexWrap: "wrap" }}>
          {selectedSkillType === "READING" ? (
            <>
              <button
                className="btn-primary"
                onClick={() => handleOpenModal(null, false, 'createSection')}
                disabled={!selectedExamId}
                style={{ backgroundColor: "#0284c7" }}
              >
                Tải ảnh bài đọc lên
              </button>
              <button
                className="btn-primary"
                onClick={() => handleOpenModal()}
                disabled={!selectedExamId}
                style={{ backgroundColor: "#16a34a" }}
              >
                + Thêm câu hỏi
              </button>
              <button
                className="btn-primary"
                onClick={() => handleOpenModal(null, false, 'batchQuestions')}
                disabled={!selectedExamId}
                style={{ backgroundColor: "#059669" }}
              >
                Thêm nhiều câu hỏi
              </button>
            </>
          ) : selectedSkillType === "LISTENING" ? (
            <>
              <button
                className="btn-primary"
                onClick={() => handleOpenModal()}
                disabled={!selectedExamId}
              >
                + Thêm câu hỏi
              </button>
              <button
                className="btn-primary"
                onClick={() => handleOpenModal(null, false, 'batchQuestions')}
                disabled={!selectedExamId}
                style={{ backgroundColor: "#059669" }}
              >
                Thêm nhiều câu hỏi
              </button>
              <button
                className="btn-primary"
                onClick={() => handleOpenModal(null, true)}
                disabled={!selectedExamId}
                style={{ backgroundColor: "#dc2626" }}
              >
                Tải âm thanh phần thi lên
              </button>
            </>
          ) : (
            <button
              className="btn-primary"
              onClick={() => handleOpenModal()}
              disabled={!selectedExamId || !selectedSkillType}
            >
              + Thêm câu hỏi
            </button>
          )}
        </div>
      </div>

      {error && <div className="error-message">{error}</div>}

      <div style={{ display: "flex", gap: "20px", marginBottom: "20px" }}>
        <div className="form-group" style={{ flex: 1 }}>
          <label>Chọn đề thi:</label>
          <select
            value={selectedExamId || ""}
            onChange={(e) => {
              console.log("🔄 Exam selection changed to:", e.target.value);
              setSelectedExamId(e.target.value);
              setQuestions([]);
            }}
            style={{ padding: "10px", fontSize: "1rem" }}
          >
            <option value="">-- Chọn đề thi --</option>
            {exams.map((exam) => (
              <option key={exam.id} value={exam.id}>
                {exam.title} {exam.examParts ? `(${exam.examParts.length} phần thi)` : '(chưa có phần thi)'}
              </option>
            ))}
          </select>
        </div>

        <div className="form-group" style={{ flex: 1 }}>
          <label>Chọn kỹ năng:</label>
          <select
            value={selectedSkillType || ""}
            onChange={(e) => {
              setSelectedSkillType(e.target.value);
              setQuestions([]);
            }}
            disabled={!selectedExamId}
            style={{ padding: "10px", fontSize: "1rem" }}
          >
            <option value="">-- Chọn kỹ năng --</option>
            {skillTypes.map((skill) => (
              <option key={skill.value} value={skill.value}>
                {skill.label}
              </option>
            ))}
          </select>
        </div>
      </div>

      {!selectedExamId || !selectedSkillType ? (
        <div className="empty-state">
          <div className="empty-icon">❓</div>
          <h3>Vui lòng chọn đề thi và kỹ năng</h3>
          <p>Chọn đề thi và kỹ năng để quản lý câu hỏi.</p>
        </div>
      ) : loading ? (
        <div className="loading">Đang tải câu hỏi…</div>
      ) : questions.length === 0 ? (
        <div className="empty-state">
          <div className="empty-icon">❓</div>
          <h3>Chưa có câu hỏi</h3>
          <p>Thêm câu hỏi để bắt đầu.</p>
        </div>
      ) : (
        <table className="admin-table">
          <thead>
            <tr>
              <th>Mã</th>
              <th>Kỹ năng</th>
              <th>Phần thi</th>
              <th>Nội dung</th>
              {(selectedSkillType === "LISTENING" || selectedSkillType === "READING") && (
                <th>Đáp án đúng</th>
              )}
              <th>Điểm tối đa</th>
              <th>Các phương án</th>
              <th>Ảnh / Âm thanh</th>
              <th>Thao tác</th>
            </tr>
          </thead>
          <tbody>
            {questions.map((question, index) => {
              // Find correct answer text for READING/LISTENING
              let correctAnswerText = "-";
              if (question.correctOptionId && question.optionRes) {
                const correctOption = question.optionRes.find(opt => opt.id === question.correctOptionId);
                correctAnswerText = correctOption ? correctOption.content : "-";
              }

              return (
                <tr key={question.id}>
                  <td>{question.id}</td>
                  <td>{question.skillType}</td>
                  <td>{question.section || "-"}</td>
                  <td title={question.content}>{question.content?.substring(0, 40) || "..."}...</td>
                  {(selectedSkillType === "LISTENING" || selectedSkillType === "READING") && (
                    <td>{correctAnswerText || "-"}</td>
                  )}
                  <td>{question.maxScore || "-"}</td>
                  <td>{question.optionRes?.length > 0 ? `${question.optionRes.length} phương án` : "-"}</td>
                  <td>
                    {question.audioUrl && <span title={question.audioUrl}>🔊 </span>}
                    {question.imageUrl && <span title={question.imageUrl}>🖼️ </span>}
                    {!question.audioUrl && !question.imageUrl && "-"}
                  </td>
                  <td>
                    <div className="action-buttons">
                      <button
                        className="btn-edit"
                        onClick={() => handleOpenModal(question)}
                      >
                        Sửa
                      </button>
                      <button
                        className="btn-delete"
                        onClick={() => handleDelete(question.id)}
                      >
                        Xóa
                      </button>
                    </div>
                  </td>
                </tr>
              );
            })}
          </tbody>
        </table>
      )}

      {showModal && (
        <div className="modal-overlay" onClick={handleCloseModal}>
          <div className="modal-content" onClick={(e) => e.stopPropagation()} style={{ maxWidth: (isSectionMode || readingMode !== 'single' || listeningMode !== 'single') ? "800px" : "600px" }}>
            <h2>
              {editingQuestion ? "Chỉnh sửa câu hỏi" : 
               readingMode === 'createSection' ? "Tải ảnh bài đọc Reading lên" :
               readingMode === 'batchQuestions' ? "Thêm nhiều câu hỏi Reading vào phần thi" :
               listeningMode === 'batchQuestions' ? "Thêm nhiều câu hỏi Listening vào phần thi" :
               isSectionMode ? "Tải âm thanh cho phần thi" : 
               "Thêm câu hỏi"}
            </h2>
            <form onSubmit={handleSubmit}>
              {isSectionMode && formData.questionType === "LISTENING" && (
                <>
                  <div className="alert" style={{ backgroundColor: "#e0f2fe", padding: "15px", borderRadius: "8px", marginBottom: "20px", border: "1px solid #0284c7" }}>
                    <p style={{ margin: 0, color: "#0c4a6e", fontSize: "0.95rem" }}>
                      ℹ️ <strong>Tải âm thanh cho các câu hỏi đã có:</strong> Tạo các câu hỏi Listening và gán vào phần thi trước, sau đó tải âm thanh lên. Các câu hỏi trong cùng phần thi dùng chung âm thanh.
                    </p>
                  </div>
                  <div className="form-group">
                    <label>Tên phần thi *</label>
                    <select
                      name="sectionName"
                      value={formData.sectionName}
                      onChange={handleInputChange}
                      required
                    >
                      <option value="">-- Chọn phần thi --</option>
                      <option value="SECTION1">Section 1</option>
                      <option value="SECTION2">Section 2</option>
                      <option value="SECTION3">Section 3</option>
                      <option value="SECTION4">Section 4</option>
                      <option value="SECTION5">Section 5</option>
                    </select>
                  </div>
                  <div className="form-group">
                    <label>Tệp âm thanh phần thi *</label>
                    <input
                      type="file"
                      accept="audio/*"
                      onChange={handleAudioChange}
                      required={!audioFile}
                    />
                    {audioFile && (
                      <p style={{ marginTop: "10px", fontSize: "0.9rem", color: "#059669" }}>
                        ✓ Selected: {audioFile.name}
                      </p>
                    )}
                  </div>
                  <div className="form-group">
                    <label>Bản chép lời âm thanh (không bắt buộc)</label>
                    <textarea
                      name="transcript"
                      value={formData.transcript}
                      onChange={handleInputChange}
                      rows="8"
                      placeholder="Enter the transcript of the audio file here...\n\nExample:\nSpeaker 1: Hello, welcome to our store.\nSpeaker 2: Thank you! I'm looking for..."
                      style={{ fontFamily: 'monospace', fontSize: '0.9rem' }}
                    />
                    <small style={{ color: '#666', fontSize: '0.85rem', marginTop: '5px', display: 'block' }}>
                      Nhập bản chép lời đầy đủ để học viên tham khảo.
                    </small>
                  </div>
                </>
              )}

              {readingMode === 'createSection' && (
                <>
                  <div className="alert" style={{ backgroundColor: "#dbeafe", padding: "15px", borderRadius: "8px", marginBottom: "20px", border: "1px solid #0284c7" }}>
                    <p style={{ margin: 0, color: "#1e3a8a", fontSize: "0.95rem" }}>
                      ℹ️ <strong>Tải ảnh cho các câu hỏi đã có:</strong> Tạo các câu hỏi Reading và gán vào phần thi trước, sau đó tải ảnh bài đọc lên. Các câu hỏi trong cùng phần thi dùng chung ảnh.
                    </p>
                  </div>
                  <div className="form-group">
                    <label>Phần thi *</label>
                    <select
                      name="sectionName"
                      value={formData.sectionName}
                      onChange={handleInputChange}
                      required
                    >
                      <option value="">-- Chọn phần thi --</option>
                      <option value="SECTION1">Section 1</option>
                      <option value="SECTION2">Section 2</option>
                      <option value="SECTION3">Section 3</option>
                      <option value="SECTION4">Section 4</option>
                      <option value="SECTION5">Section 5</option>
                    </select>
                    <small style={{ color: '#666', fontSize: '0.85rem', marginTop: '5px', display: 'block' }}>
                      Chọn phần thi sử dụng ảnh này
                    </small>
                  </div>
                  <div className="form-group">
                    <label>Tệp ảnh bài đọc {currentImageUrl && "(Không bắt buộc; để trống để giữ bản hiện tại)"}</label>
                    <input
                      type="file"
                      accept="image/*"
                      onChange={handleImageChange}
                      required={!imageFile && !currentImageUrl}
                    />
                    {currentImageUrl && !imageFile && (
                      <div style={{ marginTop: "15px" }}>
                        <p style={{ fontSize: "0.9rem", color: "#059669", marginBottom: "10px", fontWeight: "500" }}>
                          📸 Current Image:
                        </p>
                        <div style={{ 
                          border: "2px solid #059669", 
                          borderRadius: "8px", 
                          padding: "10px", 
                          backgroundColor: "#f0fdf4",
                          textAlign: "center"
                        }}>
                          <img 
                            src={currentImageUrl} 
                            alt="Phần thi hiện tại" 
                            style={{ 
                              maxWidth: "100%", 
                              maxHeight: "300px", 
                              objectFit: "contain",
                              borderRadius: "4px"
                            }}
                          />
                          <p style={{ 
                            marginTop: "8px", 
                            fontSize: "0.85rem", 
                            color: "#166534" 
                          }}>
                            Ảnh hiện tại được giữ lại nếu bạn không tải ảnh mới.
                          </p>
                        </div>
                      </div>
                    )}
                    {imageFile && (
                      <div style={{ marginTop: "15px" }}>
                        <p style={{ fontSize: "0.9rem", color: "#0284c7", marginBottom: "10px", fontWeight: "500" }}>
                          {currentImageUrl ? "🔄 New Image (will replace current):" : "✓ Selected:"}
                        </p>
                        <p style={{ fontSize: "0.85rem", color: "#666", marginBottom: "10px" }}>
                          {imageFile.name}
                        </p>
                        {imagePreview && (
                          <div style={{ 
                            border: "2px solid #0284c7", 
                            borderRadius: "8px", 
                            padding: "10px", 
                            backgroundColor: "#f0f9ff",
                            textAlign: "center"
                          }}>
                            <img 
                              src={imagePreview} 
                              alt="Preview" 
                              style={{ 
                                maxWidth: "100%", 
                                maxHeight: "300px", 
                                objectFit: "contain",
                                borderRadius: "4px"
                              }}
                            />
                            <p style={{ 
                              marginTop: "8px", 
                              fontSize: "0.85rem", 
                              color: "#0369a1" 
                            }}>
                              Xem trước ảnh mới; chọn lại tệp nếu muốn thay đổi.
                            </p>
                          </div>
                        )}
                      </div>
                    )}
                  </div>
                </>
              )}

              {readingMode === 'batchQuestions' && (
                <>
                  <div className="alert" style={{ backgroundColor: "#dcfce7", padding: "15px", borderRadius: "8px", marginBottom: "20px", border: "1px solid #16a34a" }}>
                    <p style={{ margin: 0, color: "#14532d", fontSize: "0.95rem" }}>
                      ℹ️ <strong>Thêm nhiều câu hỏi vào phần thi.</strong> Chọn phần thi và thêm câu hỏi, sau đó dùng nút tải ảnh để bổ sung ảnh bài đọc.
                    </p>
                  </div>
                  <div className="form-group">
                    <label>Phần thi *</label>
                    <select
                      name="sectionName"
                      value={formData.sectionName}
                      onChange={handleInputChange}
                      required
                    >
                      <option value="">-- Chọn phần thi --</option>
                      <option value="SECTION1">Section 1</option>
                      <option value="SECTION2">Section 2</option>
                      <option value="SECTION3">Section 3</option>
                      <option value="SECTION4">Section 4</option>
                      <option value="SECTION5">Section 5</option>
                    </select>
                    <small style={{ color: '#666', fontSize: '0.85rem', marginTop: '5px', display: 'block' }}>
                      Chọn phần thi chứa các câu hỏi này
                    </small>
                  </div>

                  {/* Questions List for Reading Passage */}
                  <div style={{ marginTop: "20px", padding: "15px", backgroundColor: "#f9fafb", borderRadius: "8px", border: "1px solid #e5e7eb" }}>
                    <h3 style={{ marginTop: 0, marginBottom: "15px", fontSize: "1.1rem" }}>Câu hỏi ({sectionQuestions.length})</h3>
                    
                    {/* Add Question Form */}
                    <div className="form-group">
                      <label>Nội dung câu hỏi (không bắt buộc)</label>
                      <textarea
                        name="questionText"
                        value={formData.questionText}
                        onChange={handleInputChange}
                        rows="2"
                        placeholder="Không bắt buộc; để trống nếu các câu hỏi dùng chung bài đọc."
                      />
                    </div>

                    <div className="form-group">
                      <label>Các phương án *</label>
                      {formData.options.map((option, index) => (
                        <input
                          key={index}
                          type="text"
                          value={option}
                          onChange={(e) => handleOptionChange(index, e.target.value)}
                          placeholder={`Phương án ${index + 1}`}
                          style={{ marginBottom: "10px" }}
                        />
                      ))}
                    </div>

                    <div className="form-group">
                      <label>Đáp án đúng *</label>
                      <select
                        name="correctTempId"
                        value={formData.correctTempId}
                        onChange={handleInputChange}
                      >
                        <option value="">-- Chọn đáp án đúng --</option>
                        {formData.options.filter(opt => opt.trim() !== "").map((option, idx) => (
                          <option key={idx} value={`a${idx + 1}`}>
                            Phương án {idx + 1}: {option}
                          </option>
                        ))}
                      </select>
                    </div>

                    <div className="form-group">
                      <label>Điểm *</label>
                      <input
                        type="number"
                        name="points"
                        value={formData.points}
                        onChange={handleInputChange}
                        min="1"
                      />
                    </div>

                    <button
                      type="button"
                      className="btn-primary"
                      onClick={handleAddQuestionToSection}
                      style={{ width: "100%", marginBottom: "15px" }}
                    >
                      + Thêm câu hỏi vào bài đọc
                    </button>

                    {/* Display Added Questions */}
                    {sectionQuestions.length > 0 && (
                      <div style={{ marginTop: "15px" }}>
                        {sectionQuestions.map((q, index) => (
                          <div key={index} style={{ padding: "10px", backgroundColor: "white", borderRadius: "6px", marginBottom: "10px", border: "1px solid #d1d5db" }}>
                            <div style={{ display: "flex", justifyContent: "space-between", alignItems: "start" }}>
                              <div style={{ flex: 1 }}>
                                <strong>Q{index + 1}:</strong> {q.content}
                                <div style={{ marginTop: "5px", fontSize: "0.9rem", color: "#059669" }}>
                                  ✓ Correct: {q.correctAnswer} | Điểm: {q.maxScore}
                                </div>
                              </div>
                              <button
                                type="button"
                                onClick={() => handleRemoveQuestionFromSection(index)}
                                style={{ marginLeft: "10px", padding: "5px 10px", backgroundColor: "#ef4444", color: "white", border: "none", borderRadius: "4px", cursor: "pointer" }}
                              >
                                Xóa
                              </button>
                            </div>
                          </div>
                        ))}
                      </div>
                    )}
                  </div>
                </>
              )}

              {listeningMode === 'batchQuestions' && (
                <>
                  <div className="alert" style={{ backgroundColor: "#e0f2fe", padding: "15px", borderRadius: "8px", marginBottom: "20px", border: "1px solid #0284c7" }}>
                    <p style={{ margin: 0, color: "#0c4a6e", fontSize: "0.95rem" }}>
                      ℹ️ <strong>Thêm nhiều câu hỏi Listening vào phần thi.</strong> Chọn phần thi và thêm câu hỏi, sau đó dùng nút tải âm thanh để bổ sung tệp nghe.
                    </p>
                  </div>
                  <div className="form-group">
                    <label>Phần thi *</label>
                    <select
                      name="sectionName"
                      value={formData.sectionName}
                      onChange={handleInputChange}
                      required
                    >
                      <option value="">-- Chọn phần thi --</option>
                      <option value="SECTION1">Section 1</option>
                      <option value="SECTION2">Section 2</option>
                      <option value="SECTION3">Section 3</option>
                      <option value="SECTION4">Section 4</option>
                      <option value="SECTION5">Section 5</option>
                    </select>
                    <small style={{ color: '#666', fontSize: '0.85rem', marginTop: '5px', display: 'block' }}>
                      Chọn phần thi chứa các câu hỏi Listening này
                    </small>
                  </div>

                  {/* Questions List for Listening Section */}
                  <div style={{ marginTop: "20px", padding: "15px", backgroundColor: "#f9fafb", borderRadius: "8px", border: "1px solid #e5e7eb" }}>
                    <h3 style={{ marginTop: 0, marginBottom: "15px", fontSize: "1.1rem" }}>Câu hỏi Listening ({sectionQuestions.length})</h3>
                    
                    {/* Add Question Form */}
                    <div className="form-group">
                      <label>Nội dung câu hỏi (không bắt buộc)</label>
                      <textarea
                        name="questionText"
                        value={formData.questionText}
                        onChange={handleInputChange}
                        rows="2"
                        placeholder="Không bắt buộc; để trống nếu câu hỏi dùng chung âm thanh."
                      />
                    </div>

                    <div className="form-group">
                      <label>Các phương án *</label>
                      {formData.options.map((option, index) => (
                        <input
                          key={index}
                          type="text"
                          value={option}
                          onChange={(e) => handleOptionChange(index, e.target.value)}
                          placeholder={`Phương án ${index + 1}`}
                          style={{ marginBottom: "10px" }}
                        />
                      ))}
                    </div>

                    <div className="form-group">
                      <label>Đáp án đúng *</label>
                      <select
                        name="correctTempId"
                        value={formData.correctTempId}
                        onChange={handleInputChange}
                      >
                        <option value="">-- Chọn đáp án đúng --</option>
                        {formData.options.filter(opt => opt.trim() !== "").map((option, idx) => (
                          <option key={idx} value={`a${idx + 1}`}>
                            Phương án {idx + 1}: {option}
                          </option>
                        ))}
                      </select>
                    </div>

                    <div className="form-group">
                      <label>Điểm *</label>
                      <input
                        type="number"
                        name="points"
                        value={formData.points}
                        onChange={handleInputChange}
                        min="1"
                      />
                    </div>

                    <button
                      type="button"
                      className="btn-primary"
                      onClick={handleAddQuestionToSection}
                      style={{ width: "100%", marginBottom: "15px" }}
                    >
                      + Thêm câu hỏi vào phần thi
                    </button>

                    {/* Display Added Questions */}
                    {sectionQuestions.length > 0 && (
                      <div style={{ marginTop: "15px" }}>
                        {sectionQuestions.map((q, index) => (
                          <div key={index} style={{ padding: "10px", backgroundColor: "white", borderRadius: "6px", marginBottom: "10px", border: "1px solid #d1d5db" }}>
                            <div style={{ display: "flex", justifyContent: "space-between", alignItems: "start" }}>
                              <div style={{ flex: 1 }}>
                                <strong>Q{index + 1}:</strong> {q.content || "(No text)"}
                                <div style={{ marginTop: "5px", fontSize: "0.9rem", color: "#0284c7" }}>
                                  ✓ Correct: {q.correctAnswer} | Điểm: {q.maxScore}
                                </div>
                              </div>
                              <button
                                type="button"
                                onClick={() => handleRemoveQuestionFromSection(index)}
                                style={{ marginLeft: "10px", padding: "5px 10px", backgroundColor: "#ef4444", color: "white", border: "none", borderRadius: "4px", cursor: "pointer" }}
                              >
                                Xóa
                              </button>
                            </div>
                          </div>
                        ))}
                      </div>
                    )}
                  </div>
                </>
              )}

              {!isSectionMode && readingMode !== 'batchQuestions' && listeningMode !== 'batchQuestions' && (
                <div className="form-group">
                  <label>Loại câu hỏi * (hiện tại: {selectedSkillType})</label>
                  <select
                    name="questionType"
                    value={formData.questionType}
                    onChange={handleInputChange}
                    required
                    disabled={true}
                  >
                    <option value="READING">Reading</option>
                    <option value="LISTENING">Listening</option>
                    <option value="WRITING">Writing</option>
                    <option value="SPEAKING">Speaking</option>
                  </select>
                  <small style={{ color: '#666', fontSize: '0.85rem' }}>
                    Theo kỹ năng đã chọn ở trên
                  </small>
                </div>
              )}

              {!isSectionMode && listeningMode === 'single' && formData.questionType === "LISTENING" && (
                <div className="form-group">
                  <label>Phần thi (không bắt buộc, dùng để nhóm câu hỏi)</label>
                  <select
                    name="sectionName"
                    value={formData.sectionName}
                    onChange={handleInputChange}
                  >
                    <option value="">-- Không gán phần thi --</option>
                    <option value="SECTION1">Section 1</option>
                    <option value="SECTION2">Section 2</option>
                    <option value="SECTION3">Section 3</option>
                    <option value="SECTION4">Section 4</option>
                    <option value="SECTION5">Section 5</option>
                  </select>
                  <small style={{ color: '#666', fontSize: '0.85rem', marginTop: '5px', display: 'block' }}>
                    Tạo câu hỏi trước, sau đó dùng nút tải âm thanh để bổ sung âm thanh cho phần thi.
                  </small>
                </div>
              )}

              {!isSectionMode && readingMode === 'single' && formData.questionType === "READING" && (
                <div className="form-group">
                  <label>Phần thi *</label>
                  <select
                    name="sectionName"
                    value={formData.sectionName}
                    onChange={handleInputChange}
                    required
                  >
                    <option value="">-- Chọn phần thi --</option>
                    <option value="SECTION1">Section 1</option>
                    <option value="SECTION2">Section 2</option>
                    <option value="SECTION3">Section 3</option>
                    <option value="SECTION4">Section 4</option>
                    <option value="SECTION5">Section 5</option>
                  </select>
                  <small style={{ color: '#666', fontSize: '0.85rem', marginTop: '5px', display: 'block' }}>
                    Tạo câu hỏi trước, sau đó dùng nút tải ảnh để bổ sung ảnh bài đọc.
                  </small>
                </div>
              )}

              {!isSectionMode && readingMode === 'single' && listeningMode === 'single' && (formData.questionType === "READING" || formData.questionType === "LISTENING") && (
                <>
                  <div className="form-group">
                    <label>Nội dung câu hỏi {formData.questionType === "READING" ? "(Optional)" : "*"}</label>
                    <textarea
                      name="questionText"
                      value={formData.questionText}
                      onChange={handleInputChange}
                      rows="3"
                      required={formData.questionType !== "READING"}
                      placeholder={formData.questionType === "READING" ? "Không bắt buộc; để trống nếu các câu hỏi dùng chung bài đọc." : "Nhập nội dung câu hỏi bằng tiếng Anh…"}
                    />
                  </div>

                  <div className="form-group">
                    <label>Các phương án (để trống nếu không phải trắc nghiệm)</label>
                    {formData.options.map((option, index) => (
                      <input
                        key={index}
                        type="text"
                        value={option}
                        onChange={(e) => handleOptionChange(index, e.target.value)}
                        placeholder={`Phương án ${index + 1}`}
                        style={{ marginBottom: "10px" }}
                      />
                    ))}
                  </div>

                  {(formData.questionType === "READING" || formData.questionType === "LISTENING") && (
                    <div className="form-group">
                      <label>Đáp án đúng (chọn từ các phương án) *</label>
                      <select
                        name="correctTempId"
                        value={formData.correctTempId}
                        onChange={handleInputChange}
                        required
                      >
                        <option value="">-- Chọn đáp án đúng --</option>
                        {formData.options.filter(opt => opt.trim() !== "").map((option, idx) => (
                          <option key={idx} value={`temp-${idx}`}>
                            Phương án {idx + 1}: {option}
                          </option>
                        ))}
                      </select>
                    </div>
                  )}

                  <div className="form-group">
                    <label>Điểm *</label>
                    <input
                      type="number"
                      name="points"
                      value={formData.points}
                      onChange={handleInputChange}
                      min="1"
                      required
                    />
                  </div>

                  <div className="form-group">
                    <label>Giải thích</label>
                    <textarea
                      name="explanation"
                      value={formData.explanation}
                      onChange={handleInputChange}
                      rows="3"
                    />
                  </div>
                </>
              )}

              {!isSectionMode && formData.questionType === "WRITING" && (
                <>
                  <div className="form-group">
                    <label>Task *</label>
                    <select
                      name="sectionName"
                      value={formData.sectionName}
                      onChange={handleInputChange}
                      required
                    >
                      <option value="">-- Chọn Task --</option>
                      <option value="task1">Task 1 (mô tả biểu đồ / hình ảnh)</option>
                      <option value="task2">Task 2 (bài luận)</option>
                    </select>
                    <small style={{ color: '#666', fontSize: '0.85rem', marginTop: '5px', display: 'block' }}>
                      Task 1 cần ảnh biểu đồ; Task 2 là bài luận.
                    </small>
                  </div>

                  <div className="form-group">
                    <label>Nội dung câu hỏi *</label>
                    <ReactQuill
                      theme="snow"
                      value={formData.questionText}
                      onChange={(value) => setFormData(prev => ({ ...prev, questionText: value }))}
                      placeholder="Nhập đề bài hoặc hướng dẫn Writing bằng tiếng Anh…"
                      modules={{
                        toolbar: [
                          [{ 'header': [1, 2, 3, false] }],
                          ['bold', 'italic', 'underline', 'strike'],
                          [{ 'list': 'ordered'}, { 'list': 'bullet' }],
                          [{ 'indent': '-1'}, { 'indent': '+1' }],
                          ['link'],
                          ['clean']
                        ]
                      }}
                      style={{ backgroundColor: 'white', minHeight: '150px' }}
                    />
                  </div>

                  {formData.sectionName === 'task1' && (
                    <div className="form-group">
                      <label>Ảnh câu hỏi {editingQuestion?.imageUrl ? "(Không bắt buộc; để trống để giữ bản hiện tại)" : "(Bắt buộc với Task 1)"}</label>
                      <input
                        type="file"
                        accept="image/*"
                        onChange={handleImageChange}
                        required={formData.sectionName === 'task1' && !editingQuestion?.imageUrl}
                      />
                      {imageFile && (
                        <p style={{ marginTop: "10px", fontSize: "0.9rem", color: "#059669" }}>
                          ✓ New image selected: {imageFile.name}
                        </p>
                      )}
                      {editingQuestion?.imageUrl && !imageFile && (
                        <div style={{ marginTop: "10px" }}>
                          <p style={{ fontSize: "0.9rem", color: "#059669", marginBottom: "8px", fontWeight: "500" }}>
                            📸 Current Image:
                          </p>
                          <img 
                            src={editingQuestion.imageUrl} 
                            alt="Câu hỏi hiện tại" 
                            style={{ maxWidth: "200px", maxHeight: "200px", objectFit: "contain", border: "1px solid #e5e7eb", borderRadius: "4px" }}
                          />
                          <p style={{ fontSize: "0.85rem", color: "#666", marginTop: "8px" }}>
                            Tải tệp mới để thay ảnh hiện tại
                          </p>
                        </div>
                      )}
                    </div>
                  )}

                  <div className="form-group">
                    <label>Điểm *</label>
                    <input
                      type="number"
                      name="points"
                      value={formData.points}
                      onChange={handleInputChange}
                      min="1"
                      required
                    />
                  </div>
                </>
              )}

              {!isSectionMode && formData.questionType === "SPEAKING" && (
                <>
                  <div className="form-group">
                    <label>Part *</label>
                    <select
                      name="sectionName"
                      value={formData.sectionName}
                      onChange={handleInputChange}
                      required
                    >
                      <option value="">-- Chọn Part --</option>
                      <option value="part1">Part 1 (phỏng vấn)</option>
                      <option value="part2">Part 2 (trình bày cá nhân)</option>
                      <option value="part3">Part 3 (thảo luận)</option>
                    </select>
                    <small style={{ color: '#666', fontSize: '0.85rem', marginTop: '5px', display: 'block' }}>
                      Part 1: giới thiệu và phỏng vấn; Part 2: trình bày cá nhân; Part 3: thảo luận.
                    </small>
                  </div>

                  <div className="form-group">
                    <label>Nội dung câu hỏi *</label>
                    <ReactQuill
                      theme="snow"
                      value={formData.questionText}
                      onChange={(value) => setFormData(prev => ({ ...prev, questionText: value }))}
                      placeholder="Nhập câu hỏi hoặc chủ đề Speaking bằng tiếng Anh…"
                      modules={{
                        toolbar: [
                          [{ 'header': [1, 2, 3, false] }],
                          ['bold', 'italic', 'underline', 'strike'],
                          [{ 'list': 'ordered'}, { 'list': 'bullet' }],
                          [{ 'indent': '-1'}, { 'indent': '+1' }],
                          ['link'],
                          ['clean']
                        ]
                      }}
                      style={{ backgroundColor: 'white', minHeight: '150px' }}
                    />
                  </div>

                  <div className="form-group">
                    <label>Điểm *</label>
                    <input
                      type="number"
                      name="points"
                      value={formData.points}
                      onChange={handleInputChange}
                      min="1"
                      required
                    />
                  </div>
                </>
              )}

              <div className="form-actions">
                <button
                  type="button"
                  className="btn-secondary"
                  onClick={handleCloseModal}
                >
                  Hủy
                </button>
                <button 
                  type="submit" 
                  className="btn-primary"
                >
                  {editingQuestion ? "Cập nhật" : 
                   readingMode === 'createSection' ? "Tải ảnh lên" :
                   readingMode === 'batchQuestions' ? `Lưu ${sectionQuestions.length} câu hỏi Reading` :
                   listeningMode === 'batchQuestions' ? `Lưu ${sectionQuestions.length} câu hỏi Listening` :
                   isSectionMode ? "Tải âm thanh lên" : 
                   "Tạo mới"}
                </button>
              </div>
            </form>
          </div>
        </div>
      )}
      </div>
    </div>
  );
};

export default QuestionsManagement;
