# Git Commit Guide for HLD Mastery Repository

## 📋 Files to Commit

### **Enhanced SDE2 Curriculum Files**
- `README.md` (Updated with both tracks)
- `SDE2_ENHANCED_CURRICULUM.md` (Week 1 enhanced)
- `SDE2_WEEK2_ENHANCED.md` (Week 2 enhanced)
- `SDE2_WEEK3_ENHANCED.md` (Week 3 enhanced)
- `SDE2_WEEK4_ENHANCED.md` (Week 4 enhanced)
- `COMPLETE_CURRICULUM.md` (Original complete curriculum)

## 🚀 Git Commands to Execute

### **Step 1: Check Current Status**
```bash
cd /Users/prateeksingh/HLD_Mastery
git status
```

### **Step 2: Add All New Files**
```bash
# Add the enhanced curriculum files
git add README.md
git add SDE2_ENHANCED_CURRICULUM.md
git add SDE2_WEEK2_ENHANCED.md
git add SDE2_WEEK3_ENHANCED.md
git add SDE2_WEEK4_ENHANCED.md
git add COMPLETE_CURRICULUM.md

# Or add all files at once
git add .
```

### **Step 3: Commit with Descriptive Message**
```bash
git commit -m "feat: Add SDE2 Enhanced System Design Curriculum

- Add comprehensive SDE2-level curriculum for all 4 weeks
- Include real-world trade-off analysis and production scenarios
- Add curated resources from Netflix, Uber, Meta engineering blogs
- Include practical exercises with FAANG-scale constraints
- Update README with dual-track learning approach
- Complete original 30-day curriculum documentation

Features:
✅ Week 1: Foundations with Business Impact Analysis
✅ Week 2: Performance with Scale Challenges
✅ Week 3: Communication with Reliability Patterns
✅ Week 4: Production Systems with Real Case Studies

Target Audience: SDE2+ candidates preparing for FAANG interviews"
```

### **Step 4: Push to GitHub**
```bash
# Push to main branch
git push origin main

# Or if you're using master branch
git push origin master
```

## 📊 Alternative: Separate Commits for Each Week

If you prefer to commit each week separately for better tracking:

### **Commit Week 1**
```bash
git add README.md SDE2_ENHANCED_CURRICULUM.md
git commit -m "feat: Add SDE2 Week 1 Enhanced Curriculum

- Deep dive into requirements analysis with business impact
- Real SLA/SLO examples from Google, Netflix, WhatsApp
- Infrastructure trade-offs with cost implications
- Communication patterns with failure scenarios
- Protocol selection with performance analysis
- Production-scale exercises (Zomato, PUBG, Hotstar)"

git push origin main
```

### **Commit Week 2**
```bash
git add SDE2_WEEK2_ENHANCED.md
git commit -m "feat: Add SDE2 Week 2 Enhanced Curriculum

- Advanced caching with cache coherence problems
- Message queues with ordering guarantees
- Thread pools with backpressure handling
- Storage engines with production trade-offs
- Real scenarios: Flipkart sales, PhonePe payments
- Performance optimization at scale"

git push origin main
```

### **Commit Week 3**
```bash
git add SDE2_WEEK3_ENHANCED.md
git commit -m "feat: Add SDE2 Week 3 Enhanced Curriculum

- Service discovery with failure detection
- Video streaming protocols for global scale
- Reliability patterns with cascading failure prevention
- Message delivery guarantees in production
- Data partitioning and consistent hashing
- Complete WhatsApp-like chat system design"

git push origin main
```

### **Commit Week 4**
```bash
git add SDE2_WEEK4_ENHANCED.md
git commit -m "feat: Add SDE2 Week 4 Enhanced Curriculum

- Distributed rate limiting with Redis coordination
- ML-based auto-scaling for production systems
- Circuit breakers and bulkhead patterns
- Complete e-commerce platform design
- Advanced system design patterns
- Production-ready implementations"

git push origin main
```

### **Final Commit: Complete Curriculum**
```bash
git add COMPLETE_CURRICULUM.md
git commit -m "docs: Add complete original 30-day curriculum overview

- Comprehensive summary of all 30 days
- 6 major project implementations
- Technology stack and achievements
- Performance benchmarks and metrics
- Complete learning journey documentation"

git push origin main
```

## 🔍 Verify Your Commits

### **Check Commit History**
```bash
git log --oneline -10
```

### **Check Remote Repository**
```bash
git remote -v
git branch -a
```

### **View File Changes**
```bash
git diff HEAD~1 HEAD --name-only
```

## 📝 Additional Git Best Practices

### **Create a Feature Branch (Optional)**
```bash
# Create and switch to feature branch
git checkout -b feature/sde2-enhanced-curriculum

# Make your commits on this branch
git add .
git commit -m "feat: Add SDE2 enhanced curriculum"

# Push feature branch
git push origin feature/sde2-enhanced-curriculum

# Then create a Pull Request on GitHub
```

### **Tag the Release**
```bash
# Create a tag for this major update
git tag -a v2.0.0 -m "SDE2 Enhanced Curriculum Release

- Complete SDE2-level system design curriculum
- Production-scale scenarios and trade-off analysis
- Real-world engineering blog resources
- FAANG interview preparation content"

# Push the tag
git push origin v2.0.0
```

## 🎯 Recommended Approach

**Use the single comprehensive commit** for simplicity:

```bash
cd /Users/prateeksingh/HLD_Mastery
git add .
git commit -m "feat: Add SDE2 Enhanced System Design Curriculum

- Add comprehensive SDE2-level curriculum for all 4 weeks
- Include real-world trade-off analysis and production scenarios
- Add curated resources from Netflix, Uber, Meta engineering blogs
- Include practical exercises with FAANG-scale constraints
- Update README with dual-track learning approach
- Complete original 30-day curriculum documentation

Features:
✅ Week 1: Foundations with Business Impact Analysis
✅ Week 2: Performance with Scale Challenges
✅ Week 3: Communication with Reliability Patterns
✅ Week 4: Production Systems with Real Case Studies

Target Audience: SDE2+ candidates preparing for FAANG interviews"

git push origin main
```

This will commit all your enhanced curriculum files in one comprehensive update! 🚀