import ListPagination from "../../components/layout/ListPagination";
import usePagedList from "../../hooks/usePagedList";
import { useState, useEffect, useCallback } from 'react';
import {
  Box,
  Button,
  Table,
  TableBody,
  TableCell,
  TableContainer,
  TableHead,
  TableRow,
  Paper,
  TextField,
  Dialog,
  DialogTitle,
  DialogContent,
  DialogActions,
  Select,
  MenuItem,
  Chip,
  IconButton,
  Alert,
  CircularProgress,
  FormControl,
  InputLabel,
  Typography,
  Card,
  CardContent,
  Grid,
  Snackbar,
  Switch,
  FormControlLabel,
  Slider,
  Divider
} from '@mui/material';
import { Edit, Delete, Add, Refresh, Visibility, DeleteOutline as DeleteIcon, AddCircleOutline as AddIcon } from '@mui/icons-material';
import PropTypes from 'prop-types';
import useAxios from '../../utils/useAxios';

export default function RAGExamplesManagement() {
  const axios = useAxios(); // Use authenticated axios
  const [stats, setStats] = useState(null);
  const [filterType, setFilterType] = useState('all');
  const [filterBand, setFilterBand] = useState('all');
  const [filterTask, setFilterTask] = useState('all');
  const [openDialog, setOpenDialog] = useState(false);
  const [openViewDialog, setOpenViewDialog] = useState(false);
  const [currentExample, setCurrentExample] = useState(null);
  const [loading, setLoading] = useState(false);
  const [message, setMessage] = useState(null);

  const showMessage = (type, text) => {
    setMessage({ type, text });
  };

  const filters = {};
  if (filterType !== 'all') filters.type = filterType;
  if (filterBand !== 'all') filters.band = Number(filterBand);
  if (filterTask !== 'all') filters.task = filterTask;
  const list = usePagedList('/admin/rag-examples/page', filters);
  const examples = list.items;
  const fetchExamples = list.reload;

  const fetchStats = useCallback(async () => {
    try {
      const response = await axios.get('/admin/rag-examples/stats');
      setStats(response.data.result);
    } catch (error) {
      console.error('Error loading stats:', error);
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  useEffect(() => {
    fetchStats();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [fetchStats]);

  const handleCreate = () => {
    setCurrentExample({
      text: '',
      evaluation: {
        overallBand: 5.0,
        criteriaScores: {
          fluency_coherence: 5.0,
          lexical_resource: 5.0,
          grammatical_range_accuracy: 5.0,
          pronunciation: 5.0
        },
        detailedFeedback: '',
        examinerFeedback: '',
        strengths: [],
        areasForImprovement: []
      },
      metadata: {
        type: 'speaking',
        band: 5.0,
        task: 'task2'
      }
    });
    setOpenDialog(true);
  };

  const handleEdit = (example) => {
    // Convert from snake_case to camelCase
    const converted = {
      ...example,
      evaluation: {
        overallBand: example.evaluation.overall_band,
        criteriaScores: example.evaluation.criteria_scores,
        detailedFeedback: example.evaluation.detailed_feedback,
        examinerFeedback: example.evaluation.examiner_feedback,
        strengths: example.evaluation.strengths || [],
        areasForImprovement: example.evaluation.areas_for_improvement || []
      }
    };
    setCurrentExample(converted);
    setOpenDialog(true);
  };

  const handleView = (example) => {
    setCurrentExample(example);
    setOpenViewDialog(true);
  };

  const handleSave = async () => {
    try {
      if (!currentExample.text || !currentExample.text.trim()) {
        showMessage('error', "Nội dung không được để trống");
        return;
      }

      setLoading(true);
      
      // Prepare data for backend
      const payload = {
        text: currentExample.text,
        evaluation: currentExample.evaluation,
        metadata: currentExample.metadata
      };

      if (currentExample.id) {
        // Update
        await axios.put(`/admin/rag-examples/${currentExample.id}`, payload);
        showMessage('success', "Đã cập nhật bài mẫu");
      } else {
        // Create
        await axios.post('/admin/rag-examples', payload);
        showMessage('success', "Đã tạo bài mẫu");
      }
      
      setOpenDialog(false);
      fetchExamples();
      fetchStats();
    } catch (error) {
      console.error('Error saving example:', error);
      showMessage('error', error.response?.data?.message || "Chưa lưu được bài mẫu");
    } finally {
      setLoading(false);
    }
  };

  const handleDelete = async (id) => {
    if (!window.confirm("Bạn có chắc muốn xóa bài mẫu? Dịch vụ AI sẽ được tải lại sau thao tác này.")) {
      return;
    }

    try {
      setLoading(true);
      await axios.delete(`/admin/rag-examples/${id}`);
      showMessage('success', "Đã xóa bài mẫu");
      fetchExamples();
      fetchStats();
    } catch (error) {
      console.error('Error deleting example:', error);
      showMessage('error', "Chưa xóa được bài mẫu");
    } finally {
      setLoading(false);
    }
  };

  const handleReload = async () => {
    if (!window.confirm("Thao tác này sẽ tải lại dịch vụ AI và dựng lại chỉ mục FAISS. Tiếp tục?")) {
      return;
    }

    try {
      setLoading(true);
      await axios.post('/admin/rag-examples/reload');
      showMessage('success', "Đã tải lại dịch vụ AI");
      fetchStats();
    } catch (error) {
      console.error('Error reloading AI service:', error);
      showMessage('error', "Chưa tải lại được dịch vụ AI");
    } finally {
      setLoading(false);
    }
  };

  const getBandColor = (band) => {
    if (band >= 7.0) return 'success';
    if (band >= 6.0) return 'primary';
    if (band >= 5.0) return 'warning';
    return 'error';
  };

  return (
    <Box p={3}>
      <Box display="flex" justifyContent="space-between" alignItems="center" mb={3}>
        <Typography variant="h4">Dữ liệu tham chiếu AI</Typography>
        <Box>
          <Button
            variant="contained"
            color="primary"
            startIcon={<Add />}
            onClick={handleCreate}
            sx={{ mr: 1 }}
            disabled={loading}
          >
            Thêm bài mẫu
          </Button>
          <Button
            variant="outlined"
            startIcon={<Refresh />}
            onClick={handleReload}
            disabled={loading}
          >
            Tải lại dịch vụ AI
          </Button>
        </Box>
      </Box>

      {/* Statistics Cards */}
      {stats && (
        <Grid container spacing={2} mb={3}>
          <Grid item xs={12} md={4}>
            <Card sx={{ height: '100%' }}>
              <CardContent>
                <Typography color="textSecondary" gutterBottom>Tổng bài mẫu</Typography>
                <Typography variant="h3">{stats.total}</Typography>
              </CardContent>
            </Card>
          </Grid>
          <Grid item xs={12} md={4}>
            <Card sx={{ height: '100%' }}>
              <CardContent>
                <Typography color="textSecondary" gutterBottom>Bài mẫu Speaking</Typography>
                <Typography variant="h3">{stats.speaking?.total || 0}</Typography>
                <Typography variant="body2" color="textSecondary">
                  {stats.speaking?.by_part && Object.keys(stats.speaking.by_part).length > 0 
                    ? Object.entries(stats.speaking.by_part).map(([part, count]) => 
                        `${part}: ${count}`
                      ).join(', ')
                    : stats.speaking?.total > 0 ? "Chưa phân loại theo Part" : "Chưa có bài mẫu Speaking"}
                </Typography>
              </CardContent>
            </Card>
          </Grid>
          <Grid item xs={12} md={4}>
            <Card sx={{ height: '100%' }}>
              <CardContent>
                <Typography color="textSecondary" gutterBottom>Bài mẫu Writing</Typography>
                <Typography variant="h3">{stats.writing?.total || 0}</Typography>
                <Typography variant="body2" color="textSecondary">
                  {stats.writing?.by_task && Object.keys(stats.writing.by_task).length > 0
                    ? Object.entries(stats.writing.by_task).map(([task, count]) => 
                        `${task}: ${count}`
                      ).join(', ')
                    : stats.writing?.total > 0 ? "Chưa phân loại theo Task" : "Chưa có bài mẫu Writing"}
                </Typography>
              </CardContent>
            </Card>
          </Grid>
        </Grid>
      )}

      {/* Filters */}
      <Paper sx={{ p: 2, mb: 3 }}>
        <Grid container spacing={2} alignItems="center">
          <Grid item xs={12} sm={4}>
            <FormControl fullWidth size="small">
              <InputLabel>Kỹ năng</InputLabel>
              <Select 
                value={filterType} 
                label="Kỹ năng"
                onChange={(e) => setFilterType(e.target.value)}
              >
                <MenuItem value="all">Tất cả kỹ năng</MenuItem>
                <MenuItem value="speaking">Speaking</MenuItem>
                <MenuItem value="writing">Writing</MenuItem>
              </Select>
            </FormControl>
          </Grid>
          <Grid item xs={12} sm={4}>
            <FormControl fullWidth size="small">
              <InputLabel>Band điểm</InputLabel>
              <Select 
                value={filterBand} 
                label="Band điểm"
                onChange={(e) => setFilterBand(e.target.value)}
              >
                <MenuItem value="all">Tất cả band</MenuItem>
                {[3.0, 3.5, 4.0, 4.5, 5.0, 5.5, 6.0, 6.5, 7.0, 7.5, 8.0, 8.5, 9.0].map(band => (
                  <MenuItem key={band} value={band}>Band {band}</MenuItem>
                ))}
              </Select>
            </FormControl>
          </Grid>
          <Grid item xs={12} sm={4}>
            <FormControl fullWidth size="small">
              <InputLabel>Task/Part</InputLabel>
              <Select 
                value={filterTask} 
                label="Task/Part"
                onChange={(e) => setFilterTask(e.target.value)}
              >
                <MenuItem value="all">Tất cả</MenuItem>
                <MenuItem value="task1">Task 1</MenuItem>
                <MenuItem value="task2">Task 2</MenuItem>
                <MenuItem value="part1">Part 1</MenuItem>
                <MenuItem value="part2">Part 2</MenuItem>
                <MenuItem value="part3">Part 3</MenuItem>
              </Select>
            </FormControl>
          </Grid>
        </Grid>
      </Paper>

      {list.error && <Alert severity="error" action={<Button onClick={list.reload}>Thử lại</Button>}>{list.error}</Alert>}
      {/* Examples Table */}
      <TableContainer component={Paper}>
        <Table>
          <TableHead>
            <TableRow>
              <TableCell><strong>Mã</strong></TableCell>
              <TableCell><strong>Kỹ năng</strong></TableCell>
              <TableCell><strong>Band</strong></TableCell>
              <TableCell><strong>Task/Part</strong></TableCell>
              <TableCell><strong>Xem trước nội dung</strong></TableCell>
              <TableCell align="right"><strong>Thao tác</strong></TableCell>
            </TableRow>
          </TableHead>
          <TableBody>
            {list.busy ? (
              <TableRow>
                <TableCell colSpan={6} align="center">
                  <CircularProgress />
                </TableCell>
              </TableRow>
            ) : examples.length === 0 ? (
              <TableRow>
                <TableCell colSpan={6} align="center">
                  <Typography color="textSecondary">Chưa có bài mẫu phù hợp</Typography>
                </TableCell>
              </TableRow>
            ) : (
              examples.map((example) => (
                <TableRow key={example.id} hover>
                  <TableCell>{example.id}</TableCell>
                  <TableCell>
                    <Chip 
                      label={example.metadata.type} 
                      size="small"
                      color={example.metadata.type === 'speaking' ? 'info' : 'secondary'}
                    />
                  </TableCell>
                  <TableCell>
                    <Chip 
                      label={`Band ${example.metadata.band}`} 
                      color={getBandColor(example.metadata.band)} 
                      size="small" 
                    />
                  </TableCell>
                  <TableCell>
                    {example.metadata.task || example.metadata.part || example.metadata.parts?.join(', ') || '-'}
                  </TableCell>
                  <TableCell>
                    <Typography variant="body2" noWrap sx={{ maxWidth: 400 }}>
                      {example.text.substring(0, 100)}...
                    </Typography>
                  </TableCell>
                  <TableCell align="right">
                    <IconButton onClick={() => handleView(example)} size="small" color="info">
                      <Visibility />
                    </IconButton>
                    <IconButton onClick={() => handleEdit(example)} size="small" color="primary">
                      <Edit />
                    </IconButton>
                    <IconButton onClick={() => handleDelete(example.id)} size="small" color="error">
                      <Delete />
                    </IconButton>
                  </TableCell>
                </TableRow>
              ))
            )}
          </TableBody>
        </Table>
      </TableContainer>

      <ListPagination total={list.totalElements} page={list.page} size={list.size} onPage={list.setPage} onSize={list.setSize} busy={list.busy || loading} />
      {/* Edit/Create Dialog */}
      <ExampleDialog
        open={openDialog}
        example={currentExample}
        onClose={() => setOpenDialog(false)}
        onSave={handleSave}
        onChange={setCurrentExample}
        loading={loading}
      />

      {/* View Dialog */}
      <ViewDialog
        open={openViewDialog}
        example={currentExample}
        onClose={() => setOpenViewDialog(false)}
      />

      {/* Snackbar for messages */}
      <Snackbar
        open={!!message}
        autoHideDuration={4000}
        onClose={() => setMessage(null)}
        anchorOrigin={{ vertical: 'top', horizontal: 'right' }}
      >
        {message && (
          <Alert 
            onClose={() => setMessage(null)} 
            severity={message.type}
            sx={{ width: '100%' }}
          >
            {message.text}
          </Alert>
        )}
      </Snackbar>
    </Box>
  );
}

// Separate dialog components for better organization
function ExampleDialog({ open, example, onClose, onSave, onChange, loading }) {
  const [advancedMode, setAdvancedMode] = useState(false);
  
  if (!example) return null;

  const handleTextChange = (e) => {
    onChange({ ...example, text: e.target.value });
  };

  const handleMetadataChange = (field, value) => {
    const updates = {
      ...example,
      metadata: { ...example.metadata, [field]: value }
    };
    
    // Sync overall_band with metadata.band
    if (field === 'band') {
      updates.evaluation = {
        ...example.evaluation,
        overallBand: value
      };
    }
    
    onChange(updates);
  };

  const handleEvaluationChange = (field, value) => {
    onChange({
      ...example,
      evaluation: { ...example.evaluation, [field]: value }
    });
  };

  const handleCriteriaScoreChange = (criterion, value) => {
    onChange({
      ...example,
      evaluation: {
        ...example.evaluation,
        criteriaScores: {
          ...example.evaluation.criteriaScores,
          [criterion]: value
        }
      }
    });
  };

  const handleStrengthChange = (index, value) => {
    const newStrengths = [...(example.evaluation.strengths || [])];
    newStrengths[index] = value;
    handleEvaluationChange('strengths', newStrengths);
  };

  const addStrength = () => {
    const strengths = [...(example.evaluation.strengths || []), ''];
    handleEvaluationChange('strengths', strengths);
  };

  const removeStrength = (index) => {
    const strengths = [...(example.evaluation.strengths || [])];
    strengths.splice(index, 1);
    handleEvaluationChange('strengths', strengths);
  };

  const handleAreaChange = (index, value) => {
    const newAreas = [...(example.evaluation.areasForImprovement || [])];
    newAreas[index] = value;
    handleEvaluationChange('areasForImprovement', newAreas);
  };

  const addArea = () => {
    const areas = [...(example.evaluation.areasForImprovement || []), ''];
    handleEvaluationChange('areasForImprovement', areas);
  };

  const removeArea = (index) => {
    const areas = [...(example.evaluation.areasForImprovement || [])];
    areas.splice(index, 1);
    handleEvaluationChange('areasForImprovement', areas);
  };

  const getCriteriaLabels = () => {
    return [
      { key: 'fluency_coherence', label: 'Fluency & Coherence' },
      { key: 'lexical_resource', label: 'Lexical Resource' },
      { key: 'grammatical_range_accuracy', label: 'Grammatical Range & Accuracy' },
      { key: 'pronunciation', label: 'Pronunciation' }
    ];
  };

  return (
    <Dialog open={open} onClose={onClose} maxWidth="md" fullWidth>
      <DialogTitle>
        <Box display="flex" justifyContent="space-between" alignItems="center">
          <span>{example.id ? "Chỉnh sửa bài mẫu" : "Thêm bài mẫu"}</span>
          <FormControlLabel
            control={
              <Switch
                checked={advancedMode}
                onChange={(e) => setAdvancedMode(e.target.checked)}
                color="primary"
              />
            }
            label={
              <Box display="flex" alignItems="center" gap={1}>
                <span>Chỉnh sửa nâng cao</span>
                {!advancedMode && <Chip label="Tạo tự động" size="small" color="info" />}
              </Box>
            }
          />
        </Box>
      </DialogTitle>
      <DialogContent>
        <Box sx={{ pt: 2 }}>
          <Box sx={{ mt: 2 }}>
            {/* Metadata */}
            <Grid container spacing={2}>
              <Grid item xs={12} sm={4}>
                <FormControl fullWidth>
                  <InputLabel>Kỹ năng *</InputLabel>
                  <Select
                    value={example.metadata.type}
                    label="Kỹ năng *"
                    onChange={(e) => handleMetadataChange('type', e.target.value)}
                  >
                    <MenuItem value="speaking">Speaking</MenuItem>
                    <MenuItem value="writing">Writing</MenuItem>
                  </Select>
                </FormControl>
              </Grid>
              <Grid item xs={12} sm={4}>
                <TextField
                  fullWidth
                  label="Band điểm *"
                  type="number"
                  inputProps={{ min: 0, max: 9, step: 0.5 }}
                  value={example.metadata.band}
                  onChange={(e) => handleMetadataChange('band', parseFloat(e.target.value))}
                />
              </Grid>
              <Grid item xs={12} sm={4}>
                {example.metadata.type === 'writing' ? (
                  <FormControl fullWidth>
                    <InputLabel>Task</InputLabel>
                    <Select
                      value={example.metadata.task || ''}
                      label="Task"
                      onChange={(e) => handleMetadataChange('task', e.target.value)}
                    >
                      <MenuItem value="task1">Task 1</MenuItem>
                      <MenuItem value="task2">Task 2</MenuItem>
                    </Select>
                  </FormControl>
                ) : (
                  <TextField
                    fullWidth
                    label="Part (ví dụ: part1, part2)"
                    value={example.metadata.part || ''}
                    onChange={(e) => handleMetadataChange('part', e.target.value)}
                  />
                )}
              </Grid>
            </Grid>

            {/* Text */}
            <TextField
              fullWidth
              label="Nội dung bài mẫu *"
              multiline
              rows={6}
              value={example.text}
              onChange={handleTextChange}
              sx={{ mt: 2 }}
              placeholder="Nhập đề bài và bài làm bằng tiếng Anh…"
            />

            {/* Examiner Feedback - Always visible */}
            <TextField
              fullWidth
              label="Nhận xét của giám khảo *"
              multiline
              rows={3}
              value={example.evaluation.examinerFeedback || ''}
              onChange={(e) => handleEvaluationChange('examinerFeedback', e.target.value)}
              sx={{ mt: 2 }}
              placeholder="Nhập nhận xét tổng quan bằng tiếng Việt…"
            />

            {/* Advanced Mode Fields */}
            {advancedMode && (
              <>
                <Divider sx={{ my: 3 }}>
                  <Chip label="Thông tin nâng cao" color="primary" />
                </Divider>

                {/* Criteria Scores */}
                <Typography variant="subtitle1" sx={{ mb: 1, fontWeight: 'bold' }}>
                  Điểm từng tiêu chí (0–9)
                </Typography>
                <Grid container spacing={2}>
                  {getCriteriaLabels().map(({ key, label }) => (
                    <Grid item xs={12} sm={6} key={key}>
                      <Typography variant="caption" color="textSecondary">
                        {label}
                      </Typography>
                      <Slider
                        value={example.evaluation.criteriaScores?.[key] || 5.0}
                        onChange={(e, value) => handleCriteriaScoreChange(key, value)}
                        min={0}
                        max={9}
                        step={0.5}
                        marks
                        valueLabelDisplay="auto"
                      />
                    </Grid>
                  ))}
                </Grid>

                {/* Detailed Feedback */}
                <TextField
                  fullWidth
                  label="Nhận xét chi tiết"
                  multiline
                  rows={4}
                  value={example.evaluation.detailedFeedback || ''}
                  onChange={(e) => handleEvaluationChange('detailedFeedback', e.target.value)}
                  sx={{ mt: 3 }}
                  placeholder="Nhập nhận xét chi tiết cho từng tiêu chí…"
                />

                {/* Strengths */}
                <Box sx={{ mt: 3 }}>
                  <Box display="flex" justifyContent="space-between" alignItems="center" mb={1}>
                    <Typography variant="subtitle1" fontWeight="bold">Điểm mạnh</Typography>
                    <Button
                      size="small"
                      startIcon={<AddIcon />}
                      onClick={addStrength}
                    >
                      Thêm
                    </Button>
                  </Box>
                  {(example.evaluation.strengths || []).map((strength, index) => (
                    <Box key={index} display="flex" gap={1} mb={1}>
                      <TextField
                        fullWidth
                        size="small"
                        value={strength}
                        onChange={(e) => handleStrengthChange(index, e.target.value)}
                        placeholder="Nhập một điểm mạnh…"
                      />
                      <IconButton
                        size="small"
                        color="error"
                        onClick={() => removeStrength(index)}
                      >
                        <DeleteIcon />
                      </IconButton>
                    </Box>
                  ))}
                  {(!example.evaluation.strengths || example.evaluation.strengths.length === 0) && (
                    <Typography variant="body2" color="textSecondary" sx={{ fontStyle: 'italic' }}>
                      Để trống để tạo tự động theo band điểm
                    </Typography>
                  )}
                </Box>

                {/* Areas for Improvement */}
                <Box sx={{ mt: 3 }}>
                  <Box display="flex" justifyContent="space-between" alignItems="center" mb={1}>
                    <Typography variant="subtitle1" fontWeight="bold">Điểm cần cải thiện</Typography>
                    <Button
                      size="small"
                      startIcon={<AddIcon />}
                      onClick={addArea}
                    >
                      Thêm
                    </Button>
                  </Box>
                  {(example.evaluation.areasForImprovement || []).map((area, index) => (
                    <Box key={index} display="flex" gap={1} mb={1}>
                      <TextField
                        fullWidth
                        size="small"
                        value={area}
                        onChange={(e) => handleAreaChange(index, e.target.value)}
                        placeholder="Nhập một điểm cần cải thiện…"
                      />
                      <IconButton
                        size="small"
                        color="error"
                        onClick={() => removeArea(index)}
                      >
                        <DeleteIcon />
                      </IconButton>
                    </Box>
                  ))}
                  {(!example.evaluation.areasForImprovement || example.evaluation.areasForImprovement.length === 0) && (
                    <Typography variant="body2" color="textSecondary" sx={{ fontStyle: 'italic' }}>
                      Để trống để tạo tự động theo band điểm
                    </Typography>
                  )}
                </Box>
              </>
            )}
          </Box>
        </Box>
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose} disabled={loading}>Hủy</Button>
        <Button 
          onClick={onSave} 
          variant="contained" 
          disabled={loading || !example.text}
        >
          {loading ? <CircularProgress size={24} /> : "Lưu"}
        </Button>
      </DialogActions>
    </Dialog>
  );
}

ExampleDialog.propTypes = {
  open: PropTypes.bool.isRequired,
  example: PropTypes.shape({
    id: PropTypes.string,
    text: PropTypes.string,
    evaluation: PropTypes.shape({
      overallBand: PropTypes.number,
      criteriaScores: PropTypes.object,
      detailedFeedback: PropTypes.string,
      examinerFeedback: PropTypes.string,
      strengths: PropTypes.arrayOf(PropTypes.string),
      areasForImprovement: PropTypes.arrayOf(PropTypes.string)
    }),
    metadata: PropTypes.shape({
      type: PropTypes.string,
      band: PropTypes.number,
      task: PropTypes.string,
      part: PropTypes.string
    })
  }),
  onClose: PropTypes.func.isRequired,
  onSave: PropTypes.func.isRequired,
  onChange: PropTypes.func.isRequired,
  loading: PropTypes.bool
};

function ViewDialog({ open, example, onClose }) {
  if (!example) return null;

  return (
    <Dialog open={open} onClose={onClose} maxWidth="md" fullWidth>
      <DialogTitle>Chi tiết bài mẫu: {example.id}</DialogTitle>
      <DialogContent>
        <Box sx={{ pt: 2 }}>
          <Typography variant="subtitle2" color="textSecondary">Kỹ năng</Typography>
          <Chip label={example.metadata.type} sx={{ mb: 2 }} />

          <Typography variant="subtitle2" color="textSecondary">Band điểm</Typography>
          <Chip label={`Band ${example.metadata.band}`} color="primary" sx={{ mb: 2 }} />

          <Typography variant="subtitle2" color="textSecondary">Nội dung</Typography>
          <Paper sx={{ p: 2, mb: 2, bgcolor: 'grey.50' }}>
            <Typography variant="body2" style={{ whiteSpace: 'pre-wrap' }}>
              {example.text}
            </Typography>
          </Paper>

          {example.evaluation.examiner_feedback && (
            <>
              <Typography variant="subtitle2" color="textSecondary">Nhận xét của giám khảo</Typography>
              <Paper sx={{ p: 2, bgcolor: 'grey.50' }}>
                <Typography variant="body2">
                  {example.evaluation.examiner_feedback}
                </Typography>
              </Paper>
            </>
          )}
        </Box>
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>Đóng</Button>
      </DialogActions>
    </Dialog>
  );
}

ViewDialog.propTypes = {
  open: PropTypes.bool.isRequired,
  example: PropTypes.shape({
    id: PropTypes.string,
    text: PropTypes.string,
    evaluation: PropTypes.shape({
      examiner_feedback: PropTypes.string
    }),
    metadata: PropTypes.shape({
      type: PropTypes.string,
      band: PropTypes.number
    })
  }),
  onClose: PropTypes.func.isRequired
};
